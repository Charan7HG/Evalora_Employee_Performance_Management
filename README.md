# Evalora — Employee Performance Management System

Evalora is a full-stack employee performance management system. It gives HR teams the tools to manage staff and
reporting lines, define KPIs and performance cycles, and run the complete assessment workflow, while managers and
employees get focused dashboards and self-service workflows for their own reviews and results.

The backend is a stateless, JWT-secured Spring Boot REST API. The frontend is a React single-page application.
PostgreSQL stores all data, and Flyway owns the schema so application code never creates or alters tables.

---

## Features

### Roles

| Role | Capabilities |
|---|---|
| **ADMIN** | Global registration reviewer (single account, not tied to a company): review HR access requests at `/admin/dashboard`, approve or decline them, and suspend or restore HR accounts at `/admin/accounts` |
| **HR** | Manage employees and managers within the company workspace (including reporting lines), maintain the KPI catalogue, create and configure performance cycles, assign KPIs and employees, monitor workflow status, perform HR assessment, and publish results |
| **MANAGER** | View direct reports and team dashboards, review employee self-assessments, submit manager ratings and comments, and view results for their team |
| **EMPLOYEE** | View the current performance cycle, complete and submit self-assessments with KPI ratings and comments, and view published results |

### Main capabilities

- Stateless JWT authentication with database-backed role and account-status checks.
- HR staff management: create, update, deactivate, and reactivate employees and managers, with append-only reporting-line history. **New accounts are created pending activation; each new employee or manager receives their own activation email.**
- **HR self-service registration**: public `/hr/register` page collects full name, work email, organization, and password; the backend sends an expiring single-use email verification link. Registration and email verification never grant HR privileges: the global ADMIN must explicitly approve or reject the verified request from **HR access requests** (`/admin/dashboard`). Approval creates the company workspace (or joins an existing one by normalized name) with an enabled HR account and employee profile; the applicant receives an approval or rejection email. Duplicate emails are rejected. The production/dev HR bootstrap remains available as a recovery path when no HR account exists.
- **Employee/manager email onboarding**: HR submits details → account created with `enabled=false` → activation email sent → user sets own password via single-use link → account becomes enabled.
- KPI catalogues are grouped by job category. Draft cycles use employee profiles to match KPIs. For each category, manager weights must total 75% and HR weights 25%. Only drafts can be deleted.
- Performance cycle lifecycle: draft, publish, in progress, completed, and results published.
- Employee self-assessment, manager assessment, HR assessment, and final scoring.
- Role-specific dashboards with workflow counters and current-cycle information.
- Published results with frozen KPI snapshots and persisted scores.
- Swagger / OpenAPI documentation for the REST API.
- Versioned PostgreSQL schema migrations (Flyway `V1`-`V12`, including multi-company boundaries and employee job categories).
- Explicit Spring profile enforcement (`EnvironmentProfileValidator` refuses startup without `dev`, `prod`, `test`, `e2e-capture`, or `e2e-bootstrap`, and rejects conflicting combinations such as `dev,prod`).
- Persistent rate limiting (`rate_limit_buckets`), durable email outbox tracking (`email_outbox_messages`) for HR verification and approval/rejection email with honest `ACCEPTED` provider-handoff status, scheduled retries, and admin-only inspection/retry endpoints (`/api/admin/email-outbox`).
- Configurable CORS allow-list, environment-driven configuration, and separate local/production Spring profiles.
- Password policy enforces 8+ characters and BCrypt's 72 UTF-8 byte ceiling across registration, activation, reset, change, login, and bootstrap seeders.
- Expired or terminal HR registration requests have password hashes and verification tokens scrubbed immediately and are purged after 90 days.
- Forgot password with a 6-digit OTP delivered by the configured email provider (JavaMailSender SMTP with authentication and STARTTLS when the `gmail` profile is active, or the legacy Brevo HTTP API when it is off). Same generic response for unknown, disabled, and existing accounts. HTML email templates cover activation, HR email verification, HR approval/rejection, and password reset; delivery failures are reported safely and secrets/OTPs are never logged. Note: password-reset OTPs are currently stored in process-local memory (see [`docs/DEPLOYMENT_CONFIGURATION.md`](docs/DEPLOYMENT_CONFIGURATION.md#10-process-local-otp-limitation-and-proposed-persistent-storage)).
- Password reset after OTP verification.
- Change password for authenticated accounts.
- JWT session invalidation after password change or reset (token versioning).

---

## Technology stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.1.2, Spring Web MVC, Spring Security, Spring Data JPA |
| Authentication | Stateless HS256 JWT (`jjwt` 0.13.0), BCrypt password hashing (strength 12) |
| Database | PostgreSQL 16+, Flyway migrations, Hibernate schema validation only |
| Backend build | Maven Wrapper 3.3.4 (`only-script`), no local Maven installation required |
| API docs | springdoc-openapi 3.2.0 (Swagger UI + OpenAPI JSON) |
| Backend testing | JUnit, Spring Boot Test, MockMvc, AssertJ, H2 in PostgreSQL mode |
| Frontend | React 19, React Router 7, Axios, Vite 8 |
| Frontend testing | Vitest 5, Testing Library, jsdom, ESLint 10 |
| Runtime requirements | JDK 21, Node.js 20.19+ / 22.12+, PostgreSQL 16+ |

---

## Architecture overview

```
Browser (React SPA)
        │  HTTPS + JSON, Authorization: Bearer <JWT>
        ▼
Spring Boot REST API
        │  Security filter chain → controllers → services
        │  Role and account status read from the database on every request
        ▼
Spring Data JPA / Hibernate (validate only)
        ▼
PostgreSQL  ── schema created and versioned by Flyway (database/migrations)
```

- Authentication is stateless: no server session, no cookies. The JWT travels in the `Authorization` header.
- Authorization is enforced by path prefix: `/api/admin/**` → `ROLE_ADMIN`, `/api/hr/**` → `ROLE_HR`,
  `/api/manager/**` → `ROLE_MANAGER`, `/api/employee/**` → `ROLE_EMPLOYEE`.
- Company-scoped data is isolated by `company_id`; the single ADMIN account has no company. See
  [`docs/global-admin.md`](docs/global-admin.md) for provisioning and migration notes.
- Flyway migrations are applied at startup. Hibernate runs with `ddl-auto=validate` and fails fast on a schema mismatch.
- Configuration is supplied through environment variables. Real values live in an untracked `.env` file locally or in
  the platform's secret manager in production.
- CORS is an explicit allow-list. Wildcards are rejected, and credentials are disabled because the token is sent in a
  header rather than a cookie.

---

## Project directory structure

```
PMS/
├── backend/                      Spring Boot REST API (Java 21, Maven)
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd           Maven Wrapper (only-script mode)
│   ├── .mvn/wrapper/             Wrapper configuration
│   └── src/
│       ├── main/java/com/evalora/backend/
│       │   ├── config/           OpenAPI, dev HR bootstrap
│       │   ├── controller/       Auth, HR, manager and employee APIs
│       │   ├── dto/              Request/response models
│       │   ├── entity/           JPA entities and enums
│       │   ├── repository/       Spring Data repositories
│       │   ├── security/         JWT, security filter chain, CORS, error handlers
│       │   ├── service/          Authentication, management, assessment, scoring, results
│       │   └── util/             Email normalization, password policy, reset tokens
│       ├── main/resources/application.properties
│       └── test/                 H2-backed unit and integration tests
├── frontend/                     React single-page application (Vite)
│   ├── package.json
│   ├── .env.example
│   └── src/                      Pages, components, API clients, tests
├── database/
│   └── migrations/               Flyway V1–V12 SQL (canonical schema)
├── docs/                         Setup, API, security, database, scoring, admin and email docs
├── .env.example                  Local environment template (placeholders only)
├── .gitignore
└── README.md
```

---

## Prerequisites

| Tool | Version | Notes |
|---|---|---|
| JDK | **21** | `java -version` must report 21.x |
| PostgreSQL | **16 or newer** | Running locally on port 5432 for development |
| Node.js | **20.19+**, **22.12+**, or newer | Required for the frontend |
| npm | Included with Node.js | Used for install, test, lint and build |
| Maven | Not required | Use the included Maven Wrapper |
| Git | Optional | Only needed to clone/publish the repository |

> Set `JAVA_HOME` to JDK 21 for the session before running backend commands:
>
> ```powershell
> $env:JAVA_HOME = "C:\Program Files\Java\jdk-21.0.12.1"
> $env:Path = "$env:JAVA_HOME\bin;$env:Path"
> ```

---

## 1. Local PostgreSQL setup

Create a local role and database. Choose your own password; it must never be committed.

Using `psql` as the PostgreSQL superuser:

```sql
CREATE ROLE evalora_app WITH LOGIN PASSWORD 'choose-a-strong-local-password';
CREATE DATABASE evalora OWNER evalora_app;
```

Then connect to the new database and grant schema rights:

```sql
\c evalora
GRANT ALL ON SCHEMA public TO evalora_app;
```

The database name, user, and password are supplied to the backend through environment variables; they are never
hardcoded in `application.properties`.

---

## 2. Backend environment configuration

From the repository root, copy the template and fill in local values:

```powershell
Copy-Item .env.example .env
```

The backend loads the repository-root `.env` through
`spring.config.import=optional:file:../.env[.properties]` when it runs from `backend/`.

| Variable | Required | Purpose |
|---|---|---|
| `DB_URL` | Yes | JDBC URL, e.g. `jdbc:postgresql://localhost:5432/evalora` |
| `DB_USERNAME` | Yes | PostgreSQL user (`evalora_app` in the example) |
| `DB_PASSWORD` | Yes | Local database password |
| `JWT_SECRET` | Yes | HS256 signing key, at least 32 bytes. The backend refuses to start without it |
| `JWT_EXPIRATION` | No | Token lifetime in milliseconds; defaults to 8 hours (`28800000`) |
| `SPRING_PROFILES_ACTIVE` | Required (no default) | Must explicitly specify `dev`, `prod`, `test`, `e2e-capture`, or `e2e-bootstrap`. `gmail` can be added as a provider profile (e.g. `prod,gmail`). Startup fails if missing or conflicting (e.g. `dev,prod`). |
| `EVALORA_ADMIN_EMAIL` | Initial admin setup | Email for the sole global ADMIN account created at startup when set together with `EVALORA_ADMIN_PASSWORD`. Remove both after first successful login. See [`docs/global-admin.md`](docs/global-admin.md) |
| `EVALORA_ADMIN_PASSWORD` | Initial admin setup | Strong password (12+ characters, must satisfy the password policy) for the global ADMIN. Remove after first successful login |
| `EVALORA_BOOTSTRAP_HR_EMAIL` | Dev only | Initial HR account email created by the `dev` seeder |
| `EVALORA_BOOTSTRAP_HR_PASSWORD` | Dev only | Initial HR password; must satisfy the password policy |
| `EVALORA_BOOTSTRAP_HR_EMPLOYEE_CODE` | No | Defaults to `HR-001` |
| `EVALORA_BOOTSTRAP_HR_FULL_NAME` | No | Defaults to `HR Administrator` |
| `EVALORA_CORS_ALLOWED_ORIGINS` | No | Comma-separated browser origins; defaults to `http://localhost:5173` |
| `EVALORA_FRONTEND_URL` | No | Origin used in emailed activation links; defaults to `http://localhost:5173`. Must be reachable from the device that opens the email (see [Testing from a phone](#testing-from-a-phone-lan)). |
| `MIGRATIONS_LOCATION` | No | Full Flyway location override, e.g. `classpath:db/migration` |
| `PORT` | No | HTTP port; defaults to `8080` |
| `EVALORA_EMAIL_ENABLED` | No | Set to `true` to enable the configured email provider. Default: `false`. |
| `EVALORA_SMTP_HOST` | Gmail / `gmail` profile | SMTP host; defaults to `smtp.gmail.com`. Production with Brevo SMTP uses `smtp-relay.brevo.com`. Alias: `SMTP_HOST`. |
| `EVALORA_SMTP_PORT` | Gmail / `gmail` profile | SMTP port; defaults to `587` (STARTTLS). Alias: `SMTP_PORT`. |
| `EVALORA_SMTP_USERNAME` | Gmail / `gmail` profile | SMTP login that sends notifications. Alias: `SMTP_USERNAME`. |
| `EVALORA_SMTP_PASSWORD` | Gmail / `gmail` profile | Gmail App Password or Brevo SMTP key. Never the account password. Alias: `SMTP_PASSWORD`. |
| `BREVO_API_KEY` | Only for `prod` without `gmail` | Brevo HTTPS API key for Render Free. Set `SPRING_PROFILES_ACTIVE=prod` and use a verified sender. |
| `EVALORA_MAIL_FROM_ADDRESS` | Yes (when email enabled) | Sender email address. For Gmail it must match the authenticated account; for Brevo it must be a verified sender. Aliases: `MAIL_FROM_ADDRESS`, `SMTP_FROM`. |
| `EVALORA_MAIL_FROM_NAME` | No | Sender display name; defaults to `Evalora`. |
| `EVALORA_PRODUCTION_HR_EMAIL` | Prod only | Optional recovery bootstrap HR email; only creates the first HR account when none exists. |
| `EVALORA_PRODUCTION_HR_PASSWORD` | Prod only | Password for the production bootstrap HR account; BCrypt-hashed and never logged. Remove after first account creation. |
| `EVALORA_OTP_PEPPER` | Yes outside `dev` | Secret pepper for HMAC-SHA256 OTP hashing. The backend refuses to start when it is empty in any non-`dev` profile. Under `dev` it may be omitted; a random per-process pepper is used instead, so OTPs do not survive a restart. |
| `EVALORA_OTP_MAX_ATTEMPTS` | No | Maximum OTP requests per email per 15-minute window; defaults to `5`. |
| `EVALORA_OTP_RESEND_COOLDOWN` | No | Resend cooldown in seconds; defaults to `60`. |

Production Docker Compose activates `prod,gmail`, so Gmail SMTP is the email provider. Use `prod` alone to keep
Brevo, and `e2e-capture` for the file-capture provider used by E2E tests. Gmail requires a Google App Password
(https://myaccount.google.com/apppasswords), not the normal account password; the SMTP connection uses STARTTLS on
port 587. Email delivery failures are reported to the caller and never silently fall back to another provider.

Generate a local JWT secret (do not reuse it anywhere else):

```powershell
openssl rand -hex 32
```

The application starts even when the optional dev bootstrap values are empty; it never invents a default account.

### Start the backend

```powershell
cd backend
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21.0.12.1"
.\mvnw.cmd spring-boot:run
```

On Linux/macOS:

```bash
cd backend
./mvnw spring-boot:run
```

At startup:

- Flyway applies any pending migration under `database/migrations`.
- Hibernate validates the schema but does not change it.
- The API binds to `8080` unless `PORT` is set.
- The dev profile creates the bootstrap HR account when the two `EVALORA_BOOTSTRAP_HR_*` values are configured.

### Build and run the packaged jar

```powershell
cd backend
.\mvnw.cmd -DskipTests package
java -jar target\backend-0.0.1-SNAPSHOT.jar
```

The jar contains a copy of the migrations at `classpath:db/migration`, so a container can set
`MIGRATIONS_LOCATION=classpath:db/migration` and run without an external migrations folder.

---

## 3. Frontend environment configuration

```powershell
cd frontend
npm install
Copy-Item .env.example .env.local
```

`frontend/.env.example` contains:

```dotenv
VITE_API_BASE_URL=http://localhost:8080/api
```

Set `VITE_API_BASE_URL` to the backend API root. Vite inlines this value at build time, so a production build must set it
to the deployed backend URL before `npm run build`.

### Start the frontend

```powershell
cd frontend
npm run dev
```

Open the URL printed by Vite (normally `http://localhost:5173`). The backend allows that origin by default through
`EVALORA_CORS_ALLOWED_ORIGINS`. Sign-in requires a real account; no demo credentials are provided.

### Testing from a phone (LAN)

New employees receive an activation email whose link is built from `EVALORA_FRONTEND_URL`. `localhost` only works on the
laptop that runs the stack; on a phone it points at the phone itself. For a quick same-Wi-Fi test:

1. Find the laptop's IPv4 address with `ipconfig`.
2. Set both origins to that address in the root `.env`:
   ```dotenv
   EVALORA_FRONTEND_URL=http://192.168.x.x:5173
   EVALORA_CORS_ALLOWED_ORIGINS=http://192.168.x.x:5173
   ```
3. Start Vite so it listens on the LAN: `npm run dev -- --host`.
4. If Windows Defender Firewall prompts, allow Node.js on **Private** networks (or add an inbound TCP 5173 rule). Do not
   expose the port to public networks.

For real deployments use the public HTTPS frontend origin instead of a LAN address, and configure SPF/DKIM/DMARC for the
sending domain so activation and reset emails are delivered. See
[`docs/DEPLOYMENT_CONFIGURATION.md`](docs/DEPLOYMENT_CONFIGURATION.md#31-activation-links-and-testing-from-a-phone-lan)
for details.

---

## 4. Test and build commands

### Backend

```powershell
cd backend
.\mvnw.cmd test                 # unit + integration tests on H2 (no PostgreSQL required)
.\mvnw.cmd -DskipTests package  # build the executable jar
```

### Frontend

```powershell
cd frontend
npm test                        # Vitest suite
npm run lint                    # ESLint
npm run build                   # production bundle in dist/
```

The frontend build does not run tests or lint, so CI should run all three commands explicitly.

### Jenkins CI

The root `Jenkinsfile` runs the same checks on every build:

1. Backend `./mvnw -B clean verify` (H2 tests, no PostgreSQL required).
2. Frontend `npm ci`, `npm run lint`, `npm test`, `npm run build`.
3. Backend and frontend Docker image builds, only after validation passes.

The pipeline does not deploy or push images and never needs Brevo credentials, because CI uses the
`evalora.email.enabled=false` path. The PostgreSQL migration test is skipped unless `EVALORA_MIGRATION_TEST_URL` (plus
`EVALORA_MIGRATION_TEST_USERNAME` and `EVALORA_MIGRATION_TEST_PASSWORD`) is configured on the Jenkins agent; the
pipeline reports explicitly whether it ran or was skipped, so a skip is never presented as a pass.

---

## 5. API documentation (Swagger / OpenAPI)

The backend exposes springdoc-openapi endpoints (public, no token required for the documentation UI):

- Swagger UI: `http://localhost:8080/swagger-ui.html` (also `/swagger-ui/index.html`)
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Health check: `http://localhost:8080/actuator/health` (public, no token required; this is the probe used by the
  container health check and by CI)

To call protected endpoints from Swagger UI:

1. `POST /api/auth/login` with a valid email and password.
2. Copy the returned token.
3. Use the **Authorize** dialog with `Bearer <token>`.

Detailed endpoint documentation also lives in [`docs/API_DOCUMENTATION.md`](docs/API_DOCUMENTATION.md).

---

## 6. Deployment configuration overview

Evalora is environment-driven and has no committed production secrets. A deployment must provide:

| Setting | Production value |
|---|---|
| `SPRING_PROFILES_ACTIVE` | A non-`dev` value such as `prod` (disables the dev bootstrap and dev reset endpoint) |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | The deployed PostgreSQL connection details |
| `JWT_SECRET` | A fresh per-environment secret of at least 32 bytes |
| `EVALORA_OTP_PEPPER` | A fresh per-environment secret for OTP hashing; startup fails without it outside `dev` |
| `EVALORA_CORS_ALLOWED_ORIGINS` | The deployed frontend origin(s), comma-separated |
| `EVALORA_FRONTEND_URL` | The public HTTPS frontend origin used in emailed activation links (never `localhost` or a LAN address in production) |
| `MIGRATIONS_LOCATION` | `classpath:db/migration`, or an absolute `filesystem:` path |
| `PORT` | Supplied by the hosting platform when required; defaults to `8080` |
| `VITE_API_BASE_URL` | Frontend build-time API root |
| `EVALORA_EMAIL_ENABLED` | `true` when transactional email should be delivered |
| `EVALORA_SMTP_HOST`, `EVALORA_SMTP_PORT`, `EVALORA_SMTP_USERNAME`, `EVALORA_SMTP_PASSWORD` | SMTP relay credentials (Brevo: `smtp-relay.brevo.com`, port `587`, STARTTLS) |
| `EVALORA_MAIL_FROM_ADDRESS`, `EVALORA_MAIL_FROM_NAME` | Verified sender identity for activation, HR registration, and reset emails |

The jar packages the migrations, so the default container setup can use `classpath:db/migration`. Startup fails clearly
if a configured Flyway location is missing.

The repository includes the backend and frontend Dockerfiles, the Compose stack, a root `Jenkinsfile`, and deployment
manifests for the Evalora 2.0 stack: `render.yaml` (Spring Boot Docker Web Service) and `frontend/vercel.json`
(Vite static SPA with route rewrites). The Spring Boot backend must run as a Render Web Service, not as a Vercel
serverless function.

- [`docs/DEPLOYMENT_VERCEL_RENDER_NEON.md`](docs/DEPLOYMENT_VERCEL_RENDER_NEON.md): step-by-step Vercel + Render + Neon + Brevo HTTPS API deployment.
- [`docs/DEPLOYMENT_CONFIGURATION.md`](docs/DEPLOYMENT_CONFIGURATION.md): environment variable contract and Docker/Jenkins/Render requirements.

---

## 7. Security notes

- **Never commit `.env`, `.env.*`, or any file containing real credentials.** The local `.env` is ignored by
  `.gitignore`; only `.env.example` with placeholders belongs in the repository.
- The repository includes no real database password, JWT secret, bootstrap password, reset token, private key, or
  personal data. Test configuration uses an H2 in-memory database and a clearly labelled test-only JWT secret.
- Generate a separate `JWT_SECRET` for every environment. The backend refuses to start when it is missing or shorter
  than 32 bytes.
- The CORS allow-list is explicit; wildcard origins are rejected at startup.
- Dev-only features (`BootstrapHrSeeder` and the direct reset endpoint) exist only under the `dev` profile. Production
  must set a non-`dev` profile.
- Roles and account status are always read from the database at request time; the JWT `role` claim is informational only.
- Passwords are hashed with BCrypt strength 12. Reset tokens are stored as SHA-256 hashes. HR registration verification tokens are random, single-use, stored hashed, and expire quickly; HR access is granted only by explicit approval from an existing HR administrator.
- Before the first commit, verify with `git status --ignored` that `.env` and build output are not staged, and never use
  `git add -f` on secret or generated files.

---

## Documentation

| Document | Contents |
|---|---|
| [`docs/SETUP_GUIDE.md`](docs/SETUP_GUIDE.md) | Detailed local setup, migrations, profiles, troubleshooting, and workflow walkthroughs |
| [`docs/API_DOCUMENTATION.md`](docs/API_DOCUMENTATION.md) | Endpoint reference |
| [`docs/DEPLOYMENT_CONFIGURATION.md`](docs/DEPLOYMENT_CONFIGURATION.md) | Environment variables and Docker/Jenkins/Render requirements |
| [`docs/DEPLOYMENT_VERCEL_RENDER_NEON.md`](docs/DEPLOYMENT_VERCEL_RENDER_NEON.md) | Vercel frontend, Render backend, new Neon PostgreSQL, and Brevo HTTPS API deployment guide |
| [`docs/DATABASE_DESIGN.md`](docs/DATABASE_DESIGN.md) | Schema and data model |
| [`docs/ER_DIAGRAM.md`](docs/ER_DIAGRAM.md) | Entity-relationship diagram |
| [`docs/SECURITY_DESIGN.md`](docs/SECURITY_DESIGN.md) | Authentication and authorization design |
| [`docs/SCORING_LOGIC.md`](docs/SCORING_LOGIC.md) | Assessment scoring rules |
| [`docs/PERFORMANCE_WORKFLOW.md`](docs/PERFORMANCE_WORKFLOW.md) | Cycle and assessment lifecycle |
| [`docs/TESTING.md`](docs/TESTING.md) | Test strategy and coverage |
| [`frontend/README.md`](frontend/README.md) | Frontend setup and screen-by-screen behavior |
