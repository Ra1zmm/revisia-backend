# RévisIA – Projet Ingénierie Web

- **Nom :** NOM
- **Prénom :** Prénom
- **Groupe :** Groupe
- **Rapport :** [`docs/NOM_Prenom_Groupe_Pjt_IW.pdf`](docs/)

Application de révision intelligente. L'enseignant dépose un cours PDF, l'IA locale (Ollama / mistral)
propose un quiz, **l'enseignant le relit, le corrige puis le publie**. L'étudiant passe le quiz, reçoit
sa note (calculée par le serveur) et peut demander une explication IA de ses erreurs, affichée en direct.

> Principe : **l'IA propose, l'enseignant décide.** Un quiz n'est jamais publié automatiquement.

## Architecture

```
Angular :4200 ──HTTP + JWT──► gateway-service :8080 ──lb://──► auth-service :8081 ─┐
                                   │                                               ├─► PostgreSQL "revisa" :5433
                                   └──────────────lb://──► quiz-service :8082 ─────┘
                                                             │ gRPC (port trouvé via Eureka)
                                                             ▼
                                                        ai-service :8083 / gRPC :9090 ──HTTP──► Ollama :11434 (mistral)

discovery-service :8761 (Eureka)  : annuaire, tous les services s'y enregistrent
config-service    :8888           : configuration centralisée (backend/config-service/src/main/resources/config-repo/)
```

| Dossier | Rôle | Port |
|---|---|---|
| `backend/discovery-service` | Serveur Eureka (découverte des services) | 8761 |
| `backend/config-service` | Spring Cloud Config (profil `native`, fichiers dans `config-repo/`) | 8888 |
| `backend/gateway-service` | Spring Cloud Gateway : point d'entrée unique, routage, CORS | 8080 |
| `backend/auth-service` | Connexion, inscription, BCrypt, émission des JWT (table `users`) | 8081 |
| `backend/quiz-service` | Cours PDF, quiz, tentatives, notifications, GraphQL, SSE | 8082 |
| `backend/ai-service` | Serveur gRPC qui appelle Ollama (aucune base) | 8083 + gRPC 9090 |
| `frontend/` | Application Angular 22 (standalone, signals) | 4200 |

Stack : Java 17+, Spring Boot 3.2.5, Spring Cloud 2023.0.3, Spring Security + JWT, Spring Data JPA,
PostgreSQL, gRPC, GraphQL, Server-Sent Events, PDFBox, Angular 22, Ollama.

## Prérequis

- JDK 17 ou plus
- Node.js ≥ 22.22 (ou ≥ 24.15) et npm
- PostgreSQL avec la base **`revisa`** sur le port **5433** (utilisateur `postgres`)
- Ollama avec le modèle mistral : `ollama pull mistral`
- Maven n'est pas nécessaire : le wrapper `backend/mvnw.cmd` le télécharge.

## Lancement rapide sur un autre ordinateur (Windows)

1. Installer les prérequis ci-dessus (JDK 17+, Node.js, PostgreSQL, Ollama + `ollama pull mistral`).
2. Récupérer le projet : `git clone https://github.com/Ra1zmm/revisia-backend.git` puis `cd revisia-backend`.
3. Créer la base (dans psql ou pgAdmin) : `CREATE DATABASE revisa;` puis
   `psql -U postgres -p 5433 -d revisa -f database/schema.sql`
   (PostgreSQL installé sur le port par défaut 5432 ? Remplacer `5433` par `5432` partout ici.)
4. Lancer tout le backend en une commande (compile la première fois, puis démarre les 6 services
   en arrière-plan, sans fenêtre ; journaux dans `logs/`) :

   ```powershell
   powershell -ExecutionPolicy Bypass -File .\start-backend.ps1 -DbPassword "mot_de_passe_postgres"
   ```
   Port 5432 : ajouter `-DbUrl "jdbc:postgresql://localhost:5432/revisa"`.
5. Frontend : `cd frontend`, `npm install`, `npm start`, puis ouvrir http://localhost:4200
   (comptes de test plus bas).
6. Arrêter le backend : `powershell -ExecutionPolicy Bypass -File .\stop-backend.ps1`

## Lancement manuel (service par service)

**1. Base de données** (une seule fois, sans risque : le script ne modifie aucune table existante)

```powershell
psql -U postgres -p 5433 -d revisa -f database/schema.sql
```

**2. Compiler le backend** (une seule fois)

```powershell
cd backend
.\mvnw.cmd clean package -DskipTests
```

**3. Mot de passe PostgreSQL** : il n'est pas dans le dépôt. Dans les terminaux de `auth-service` et
`quiz-service`, définir d'abord la variable d'environnement :

```powershell
$env:DB_PASSWORD = "votre_mot_de_passe_postgres"
```

**4. Lancer les services, dans cet ordre, chacun dans son terminal** (attendre « Started … » avant le suivant)

```powershell
java -jar backend/discovery-service/target/discovery-service-1.0.0.jar
java -jar backend/config-service/target/config-service-1.0.0.jar
java -jar backend/auth-service/target/auth-service-1.0.0.jar
java -jar backend/ai-service/target/ai-service-1.0.0.jar
java -jar backend/quiz-service/target/quiz-service-1.0.0.jar
java -jar backend/gateway-service/target/gateway-service-1.0.0.jar
```

Vérifier sur http://localhost:8761 que les 5 services apparaissent (AUTH, QUIZ, AI, GATEWAY, CONFIG).

**5. Ollama** : `ollama serve` (souvent déjà lancé en arrière-plan).

**6. Frontend**

```powershell
cd frontend
npm install
npm start
```

Ouvrir http://localhost:4200.

## Comptes de test

| Rôle | Email | Mot de passe |
|---|---|---|
| Enseignant | prof@revisia.fr | password |
| Étudiant | etudiant1@revisia.fr | password |

## Configuration

Toute la configuration est centralisée dans `backend/config-service/src/main/resources/config-repo/` :
`application.yml` (commun : base, JWT, Eureka), puis un fichier par service.
Variables d'environnement acceptées : `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`,
`OLLAMA_URL`, `OLLAMA_MODEL`, `OLLAMA_TIMEOUT`, `CORS_ORIGINS`.

## Principaux endpoints (via la gateway :8080)

| Méthode | URL | Rôle |
|---|---|---|
| POST | `/auth/login`, `/auth/register` | public |
| POST | `/courses` (multipart PDF) | enseignant |
| POST | `/quizzes/generate` → 202 | enseignant |
| GET | `/quizzes/teacher/{id}` | enseignant |
| PUT / DELETE | `/quizzes/questions/{id}` | enseignant (quiz BROUILLON) |
| PUT | `/quizzes/{id}/publish` | enseignant |
| GET | `/quizzes/published`, `/quizzes/{id}/questions` | connecté |
| POST | `/attempts` | étudiant |
| GET | `/attempts/student/{id}` | étudiant |
| GET | `/explain/{questionId}?studentAnswer=X&token=…` (SSE) | connecté |
| GET / PUT | `/notifications/{userId}`, `/notifications/{id}/read` | connecté |
| POST | `/graphql` → `dashboard(quizId)` | enseignant |
