# Nallam HMS — Backend

The server for the Nallam Hospital Management System: a REST API under `/api/v1`, built as one Spring Boot application divided into modules (platform, patient, masters, and more to come).

## Stack

| | |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4, Spring Security, Spring Modulith |
| Database | MySQL 8 compatible (MySQL 8.4, TiDB); schema managed by Flyway |
| Sessions | Server-side, stored in the database (Spring Session JDBC) |
| Tests | JUnit 5, Testcontainers (MySQL), Spring Modulith module checks |
| Build | Maven wrapper (`./mvnw`), Spotless (google-java-format), JaCoCo |

## Run locally

Requirements: JDK 21, a MySQL 8 database, and Docker for the tests.

```bash
cp .env.example .env          # fill in the values
export $(grep -v '^#' .env | xargs)
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

The API listens on `http://localhost:8080`. Health check: `GET /actuator/health`.

## Test

```bash
./mvnw verify
```

Runs formatting checks, unit tests, integration tests against a throw-away MySQL container, module boundary checks and coverage limits. Format code with `./mvnw spotless:apply`.

## Environments

There are two environments, chosen with `SPRING_PROFILES_ACTIVE`:

| Profile | Environment | Sign-in rules |
|---|---|---|
| `dev`, `staging` | Staging | Easy sign-in for testing: passwords of 4+ characters, no two-step code, no network lock |
| `prod` | Production | Full rules: 12+ character passwords, common-password check, two-step sign-in, network lock |

Production refuses to start if any staging rule reaches it.

## Configuration

All configuration comes from environment variables; nothing secret is stored in the code. See `.env.example` for the full list.

| Variable | Purpose |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `dev`, `staging` or `prod` |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Application database connection |
| `DB_MIGRATE_USERNAME`, `DB_MIGRATE_PASSWORD` | Database user for schema changes (falls back to the application user) |
| `APP_BASE_URL`, `APP_TIMEZONE` | Public address of the app and the hospital's time zone |
| `FILE_STORAGE`, `FILE_STORAGE_PATH`, `S3_*` | Where uploaded files are kept: a local folder or a private S3-compatible bucket |
| `FILE_MAX_SIZE_MB` | Largest upload allowed |
| `SESSION_IDLE_MINUTES` | Sign-out after this many idle minutes |
| `TRUSTED_PROXY_CIDR` | Address range of the reverse proxy allowed to report the client's address |
| `SUPERADMIN_USERNAME`, `SUPERADMIN_INITIAL_PASSWORD` | First owner account, created on first start only |
| `MFA_ENCRYPTION_KEY` | 32 random bytes, base64; encrypts two-step sign-in secrets |
| `WHATSAPP_*`, `BACKUP_*`, `LOG_LEVEL_APP` | Messaging, backups and log level |

## Deploy

```bash
docker build -t nallam-hms-api .
docker run -p 8080:8080 --env-file .env nallam-hms-api
```

The image builds with the Maven wrapper and runs on a slim Java 21 runtime as a non-root user.

### Staging on Render

Staging runs on [Render](https://render.com) from the Blueprint `render.yaml` in this folder (Blueprint Path `backend/render.yaml`): the API and the web app, free plan, Singapore.

- Link for QA: https://stage-nallamhospital-web.onrender.com
- Every push to `main` rebuilds the service whose folder changed (`backend/` or `frontend/`). Nothing checks a push before Render builds it, so run `./mvnw verify` and `npm run check` first.
- Secrets are entered in Render, never in git. The names are in `render.yaml`.
- Free services sleep after 15 minutes without visitors, so the first request afterwards can take about a minute.
