# RévisIA – backend

A smart revision app built for a Web Engineering course module.
A teacher uploads a PDF course, the AI (Ollama + **mistral**) proposes a quiz, and **the teacher reviews it, then publishes it**.
Students answer, get their grade, and receive an AI explanation of their mistakes, streamed live.

> **Principle: the AI proposes, the teacher decides.** A quiz is never published automatically:
> only `PUT /quizzes/{id}/publish`, called by the owning teacher, moves a quiz to `PUBLIE`.

---

## 1. Architecture

A modular Spring Boot monolith, one package per domain:

```
com.revisia
├── auth      users, BCrypt, JWT, Spring Security (roles ENSEIGNANT = teacher / ETUDIANT = student)
├── course    PDF upload (PDFBox) -> courses table
├── ai        Ollama client, gRPC AiService, SSE endpoint /explain
├── quiz      quizzes + questions, async generation, review/publication
├── attempt   submission, server-side grading, history
├── notif     notifications (generation finished or failed)
├── gateway   GraphQL dashboard (teacher statistics)
└── common    consistent HTTP errors (ApiException, GlobalExceptionHandler)
```

```
Frontend (Angular :4200)
   │  REST + JWT        GraphQL (/graphql)        SSE (/explain)
   ▼
Spring Boot :8080 ──@Async──► gRPC client ──► gRPC AiService (127.0.0.1:9090) ──HTTP──► Ollama :11434 (mistral)
   │
   ▼
PostgreSQL "revisia" (users, courses, quizzes, questions, attempts, attempt_answers, notifications)
```

## 2. Tech stack

Java 17 · Spring Boot 3.2.5 · Maven · PostgreSQL · Spring Data JPA (`ddl-auto: none`) · Spring Security ·
JWT (jjwt 0.11.5) · BCrypt · gRPC (`net.devh:grpc-spring-boot-starter` 3.0.0.RELEASE, protobuf-maven-plugin 0.6.1,
protoc 3.23.4, grpc-java 1.58.0) · Ollama / mistral · PDFBox 3.0.1 · Spring GraphQL · Server-Sent Events.

## 3. Prerequisites

- JDK 17 or newer (the code is compiled for Java 17)
- PostgreSQL with the existing `revisia` database
- Ollama
- Maven 3.9 **or** the bundled wrapper (`mvnw` / `mvnw.cmd`), which downloads Maven automatically

## 4. Database

The application **never creates, alters or drops any table** (`spring.jpa.hibernate.ddl-auto: none`).
The JPA entities map the existing tables:

| Table | Columns used |
|---|---|
| users | id, email, password (BCrypt hash), full_name, role |
| courses | id, teacher_id, title, content, difficulty |
| quizzes | id, course_id, teacher_id, title, status |
| questions | id, quiz_id, text, option_a, option_b, option_c, option_d, correct_option, explanation |
| attempts | id, quiz_id, student_id, score, total |
| attempt_answers | id, attempt_id, question_id, chosen_option, is_correct |

Stored values (kept in French to match the existing data):
- `users.role`: `ENSEIGNANT` (teacher) / `ETUDIANT` (student). Reading also accepts lowercase, `TEACHER`, `STUDENT`, `ROLE_…`.
- `quizzes.status`: `EN_GENERATION` (generating), `BROUILLON` (draft), `PUBLIE` (published), and `ECHEC` (failed) when AI generation fails.
  If a `CHECK` constraint in your database rejects `ECHEC`, the quiz falls back to an empty `BROUILLON` (not publishable)
  and the teacher gets a failure notification: a quiz never stays stuck in `EN_GENERATION`.
- `questions.correct_option`, `attempt_answers.chosen_option`: one letter `A`–`D`.
- `attempts.score` = number of correct answers, `attempts.total` = number of questions in the quiz.

### notifications table (create once)

The `notifications` table does not exist in the original database. The script adds **only** this table:

```bash
psql -U postgres -d revisia -f database/notifications.sql
```

### PostgreSQL password

In `src/main/resources/application.yml`, `TON_MOT_DE_PASSE_POSTGRES` is a placeholder.
Never commit the real password: set an environment variable instead.

```powershell
$env:DB_PASSWORD = "your_password"
```

Other supported variables: `DB_URL`, `DB_USERNAME`, `OLLAMA_URL`, `OLLAMA_MODEL`, `OLLAMA_TIMEOUT` (s),
`JWT_SECRET` (≥ 32 characters, **set it outside local development**), `JWT_EXPIRATION_MINUTES`, `SERVER_PORT`.

## 5. Ollama

```bash
ollama pull mistral
ollama serve
```

Ollama must listen on `http://localhost:11434`. On a CPU, one generation can take several minutes
(max wait configurable with `revisia.ollama.timeout-seconds`, 300 s by default).

## 6. Build and run

```bash
mvn clean install
mvn spring-boot:run
```

Without Maven installed: `./mvnw clean install` then `./mvnw spring-boot:run` (Windows: `mvnw.cmd`).

The build generates the gRPC classes from `src/main/proto/ai.proto`
(into `target/generated-sources/protobuf`). On startup:
REST/GraphQL API on `http://localhost:8080`, gRPC server on `127.0.0.1:9090`.

## 7. Test accounts

| Role | Email | Password |
|---|---|---|
| Teacher | prof@revisia.fr | password |
| Student | etudiant1@revisia.fr | password |

## 8. REST endpoints

Every route except `/auth/login` and `/auth/register` requires `Authorization: Bearer <jwt>`.

| Method | Route | Role | Description |
|---|---|---|---|
| POST | /auth/register | public | Creates a **student** account `{email, password (≥ 8), fullName}` → 201 + token |
| POST | /auth/login | public | `{email, password}` → `{token, tokenType, expiresInSeconds, user}` |
| POST | /courses | teacher | multipart: `file` (PDF ≤ 20 MB), `title`?, `difficulty`? → 201 |
| GET | /courses/{id} | owning teacher | course with extracted text |
| POST | /quizzes/generate | teacher | `{courseId, title?, questionCount? (1–20, default 5)}` → **202** `{quizId, status:"EN_GENERATION"}` |
| GET | /quizzes/teacher/{id} | teacher (self) | own quizzes with status and question count |
| GET | /quizzes/{id}/questions | owner / student if published | students get **neither** `correctOption` **nor** `explanation` |
| PUT | /quizzes/questions/{id} | owning teacher | edits a question (draft quiz only) |
| DELETE | /quizzes/questions/{id} | owning teacher | deletes a question (draft quiz only) → 204 |
| PUT | /quizzes/{id}/publish | owning teacher | BROUILLON → PUBLIE (at least one question) |
| GET | /quizzes/published | authenticated | `PUBLIE` quizzes only |
| POST | /attempts | student | `{quizId, answers:[{questionId, chosenOption}]}` → 201, score recomputed on the server |
| GET | /attempts/student/{id} | student (self) | attempt history |
| GET | /explain/{questionId}?studentAnswer=X | student who answered / owning teacher | SSE stream |
| GET | /notifications/{userId} | self | notifications, newest first |
| PUT | /notifications/{id}/read | recipient | marks as read |

Errors: JSON `{timestamp, status, error, message}` with 400 (validation), 401 (missing/invalid token),
403 (role or ownership), 404, 409 (incompatible status), 413 (file > 20 MB), 422 (PDF without text).

Attempt results include `score`, `total`, `gradeOutOf20`, `percentage` and per-question details
(chosen answer, correct answer, explanation).

Example:

```bash
TOKEN=$(curl -s -X POST localhost:8080/auth/login -H "Content-Type: application/json" \
  -d '{"email":"prof@revisia.fr","password":"password"}' | jq -r .token)
curl -X POST localhost:8080/courses -H "Authorization: Bearer $TOKEN" -F "file=@course.pdf" -F "title=Biology"
curl -X POST localhost:8080/quizzes/generate -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"courseId":1,"questionCount":5}'
```

## 9. GraphQL

Endpoint `POST /graphql` (teacher token required). Test UI: `http://localhost:8080/graphiql`
(add the header `{"Authorization": "Bearer <jwt>"}` in the *Headers* tab).

```graphql
query {
  dashboard(quizId: 1) {
    attempts          # number of attempts
    average           # mean grade, out of 20
    worstQuestions {  # at most 5 questions, highest error rate first
      questionId
      questionText
      errorRate       # 0.0 to 1.0
    }
  }
}
```

Statistics are computed with parameterized SQL over `attempts`, `attempt_answers` and `questions`.
Only the teacher who owns the quiz can read them (otherwise a GraphQL `FORBIDDEN` error).

## 10. Why REST, GraphQL and gRPC?

- **REST** for the standard actions (login, upload, publish, submit): simple, cacheable,
  explicit HTTP status codes, easy to call from Angular.
- **GraphQL** for the dashboard: the frontend picks exactly the statistics it needs
  in a single request, without multiplying endpoints.
- **gRPC** for the internal AI service: a typed contract (`ai.proto`), binary and fast, and above all native
  **server streaming** to send the explanation chunk by chunk. The AI service sits behind this contract
  and could become a separate microservice without changing the public API.

## 11. Asynchronous generation

1. `POST /quizzes/generate` creates the quiz as `EN_GENERATION` (committed transaction) and answers **202** right away.
2. An `@Async` method (enabled by `@EnableAsync`) calls `AiService.GenerateQuiz` over gRPC,
   with a deadline (`Ollama timeout + 30 s`).
3. The gRPC service sends the course to Ollama (`format: json`), then parses and validates the JSON:
   4 distinct options, a single A–D letter, an explanation. Incomplete questions are dropped;
   if none is valid, **nothing is made up**: generation fails.
4. Success: questions saved, status `BROUILLON`, notification to the teacher.
   Failure (Ollama stopped, model missing, timeout, invalid JSON): status `ECHEC` + notification with the cause.
5. When the application restarts, quizzes left in `EN_GENERATION` are set to `ECHEC`.

## 12. Streamed explanation (SSE)

`GET /explain/{questionId}?studentAnswer=B` returns `text/event-stream`:

```
event:chunk
data:Your answer
event:chunk
data: is not the right one...
event:done
data:[FIN]
```

The controller checks access (a student must already have submitted an answer to this question,
otherwise the correct answer would leak), calls `ExplainQuestion` over gRPC, and relays every chunk received
from Ollama through an `SseEmitter`. On error, an `error` event is sent and the stream is closed; if the
client disconnects, the gRPC call (and therefore Ollama) is cancelled.

In a browser, `EventSource` cannot send headers: the token may be passed as a query parameter
**on this route only**: `/explain/12?studentAnswer=B&token=<jwt>`.

```js
const es = new EventSource(`http://localhost:8080/explain/${id}?studentAnswer=${a}&token=${jwt}`);
es.addEventListener('chunk', e => text += e.data);
es.addEventListener('done', () => es.close());
es.addEventListener('error', e => { console.error(e.data); es.close(); });
```

## 13. Security

- BCrypt passwords, never returned by the API (DTOs only, no entity is serialized).
- Signed HS256 JWT with expiry, checked on every request; sessions disabled (stateless), so CSRF is not needed.
- Role checks in `SecurityConfig` + ownership checks in the services.
- Any score sent by the client is ignored: grading happens on the server.
- Parameterized JPA and SQL queries (no string concatenation of user input).
- CORS limited to `http://localhost:4200`. gRPC server bound to `127.0.0.1`.
- `/auth/register` always creates a student account: a teacher cannot self-register.

## 14. Tests

```bash
mvn test
```

Unit tests: parsing/validation of the AI's JSON (no question is ever made up), JWT (signature,
expiry, roles), grade out of 20.
