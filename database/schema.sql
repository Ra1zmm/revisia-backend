-- =====================================================================================
-- RévisIA : schéma complet de la base PostgreSQL "revisa" (port 5433).
-- Script IDEMPOTENT : CREATE TABLE IF NOT EXISTS ne modifie jamais une table existante,
-- et les comptes de test ne sont insérés que s'ils n'existent pas déjà.
-- Exécution :  psql -U postgres -p 5433 -d revisa -f database/schema.sql
-- =====================================================================================

-- ---------- auth-service ----------
CREATE TABLE IF NOT EXISTS users (
    id         BIGSERIAL PRIMARY KEY,
    email      VARCHAR(255) NOT NULL UNIQUE,
    password   VARCHAR(255) NOT NULL,            -- hash BCrypt
    full_name  VARCHAR(255),
    role       VARCHAR(20)  NOT NULL             -- ENSEIGNANT ou ETUDIANT
);

-- ---------- quiz-service ----------
CREATE TABLE IF NOT EXISTS courses (
    id          BIGSERIAL PRIMARY KEY,
    teacher_id  BIGINT       NOT NULL REFERENCES users (id),
    title       VARCHAR(255) NOT NULL,
    content     TEXT,                            -- texte extrait du PDF
    difficulty  VARCHAR(20)
);

CREATE TABLE IF NOT EXISTS quizzes (
    id          BIGSERIAL PRIMARY KEY,
    course_id   BIGINT       NOT NULL REFERENCES courses (id) ON DELETE CASCADE,
    teacher_id  BIGINT       NOT NULL REFERENCES users (id),
    title       VARCHAR(255) NOT NULL,
    status      VARCHAR(20)  NOT NULL            -- EN_GENERATION, BROUILLON, PUBLIE, ECHEC
);

CREATE TABLE IF NOT EXISTS questions (
    id              BIGSERIAL PRIMARY KEY,
    quiz_id         BIGINT        NOT NULL REFERENCES quizzes (id) ON DELETE CASCADE,
    text            VARCHAR(1000) NOT NULL,
    option_a        VARCHAR(255)  NOT NULL,
    option_b        VARCHAR(255)  NOT NULL,
    option_c        VARCHAR(255)  NOT NULL,
    option_d        VARCHAR(255)  NOT NULL,
    correct_option  CHAR(1)       NOT NULL,      -- A, B, C ou D
    explanation     VARCHAR(2000)
);

CREATE TABLE IF NOT EXISTS attempts (
    id          BIGSERIAL PRIMARY KEY,
    quiz_id     BIGINT  NOT NULL REFERENCES quizzes (id) ON DELETE CASCADE,
    student_id  BIGINT  NOT NULL REFERENCES users (id),
    score       INTEGER NOT NULL,                -- nombre de bonnes réponses
    total       INTEGER NOT NULL                 -- nombre de questions du quiz
);

CREATE TABLE IF NOT EXISTS attempt_answers (
    id             BIGSERIAL PRIMARY KEY,
    attempt_id     BIGINT  NOT NULL REFERENCES attempts (id) ON DELETE CASCADE,
    question_id    BIGINT  NOT NULL REFERENCES questions (id) ON DELETE CASCADE,
    chosen_option  CHAR(1),
    is_correct     BOOLEAN NOT NULL
);

CREATE TABLE IF NOT EXISTS notifications (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    quiz_id     BIGINT               REFERENCES quizzes (id) ON DELETE SET NULL,
    message     TEXT        NOT NULL,
    is_read     BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_notifications_user ON notifications (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_attempts_quiz ON attempts (quiz_id);

-- ---------- comptes de test (mot de passe : "password", hashé en BCrypt) ----------
INSERT INTO users (email, password, full_name, role)
SELECT 'prof@revisia.fr', '$2a$10$dybeJ3F8a6qkSHCV9M2WJuorWKta/y96FRhnTVsqBv5Ihy2HJvqZm', 'Professeur Démo', 'ENSEIGNANT'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE email = 'prof@revisia.fr');

INSERT INTO users (email, password, full_name, role)
SELECT 'etudiant1@revisia.fr', '$2a$10$dybeJ3F8a6qkSHCV9M2WJuorWKta/y96FRhnTVsqBv5Ihy2HJvqZm', 'Étudiant Démo', 'ETUDIANT'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE email = 'etudiant1@revisia.fr');
