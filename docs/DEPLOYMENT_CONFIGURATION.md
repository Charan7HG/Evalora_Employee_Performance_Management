# Evalora — Deployment Configuration

This document lists the configuration contract Evalora expects from GitHub Actions/Jenkins, Docker, and Render. It
contains **no secret values**. The Dockerfiles, Jenkinsfile, Render manifest, and Vercel configuration are included
in the repository.

Related: `docs/SETUP_GUIDE.md` (local development).

---

## 1. Environment variables

### Backend (required)

| Variable | Required | Purpose |
|---|---|---|
| `DB_URL` | Yes | JDBC URL, e.g. `jdbc:postgresql://HOST:5432/DATABASE`. Use the provider's internal URL where available. |
| `DB_USERNAME` | Yes | Database user. |
| `DB_PASSWORD` | Yes | Database password. Store only in the platform's secret manager. |
| `JWT_SECRET` | Yes | HMAC signing secret, at least 32 bytes of UTF-8. Generate per environment; never reuse a local value. |
| `SPRING_PROFILES_ACTIVE` | Yes (no default) | Must explicitly specify `dev`, `prod`, `test`, `e2e-capture`, or `e2e-bootstrap`. Use `prod,gmail` for Gmail/Brevo SMTP or `prod` alone for the Brevo HTTP API. `dev` enables the HR bootstrap and the development password reset. |

### Backend (optional)

| Variable | Default | Purpose |
|---|---|---|
| `PORT` | `8080` | HTTP port. Render injects this automatically; `server.port=${PORT:8080}` reads it. |
| `JWT_EXPIRATION` | `28800000` | Token lifetime in milliseconds (8 hours). |
| `MIGRATIONS_LOCATION` | `filesystem:../database/migrations` | Flyway location. Use `classpath:db/migration` for the copy packaged in the jar, or `filesystem:/abs/path` for an external folder. |
| `EVALORA_CORS_ALLOWED_ORIGINS` | `http://localhost:5173` in development | Comma-separated browser origins allowed to call the API. Wildcards are rejected. The backend checks that this list includes the origin in `EVALORA_FRONTEND_URL`. Production Docker Compose requires an explicit value. |
| `EVALORA_FRONTEND_URL` | `http://localhost:5173` in development | Base URL used to build emailed activation links (`.../activate?token=...`). It must be an absolute `http`/`https` URL reachable from the device opening the email. Production startup requires an explicit valid value; never use localhost in production. |
| `EVALORA_EMAIL_ENABLED` | `false` | Enables the configured email provider. |
| `EVALORA_SMTP_HOST` | `smtp.gmail.com` | Gmail SMTP host (used only with the `gmail` profile). |
| `EVALORA_SMTP_PORT` | `587` | Gmail SMTP port; STARTTLS is required. |
| `EVALORA_SMTP_USERNAME` | empty | Gmail account that sends notifications. |
| `EVALORA_SMTP_PASSWORD` | empty | Google App Password for that account. Store only in the platform secret manager. |
| `BREVO_API_KEY` | empty | Brevo API key, used only with `prod` and no `gmail` profile. |
| `EVALORA_MAIL_FROM_ADDRESS` | `evalora@evalora.local` | Sender email address. For Gmail it must match the authenticated account. |
| `EVALORA_MAIL_FROM_NAME` | `Evalora` | Sender display name. |
| `EVALORA_OTP_PEPPER` | empty | HMAC-SHA256 pepper for OTP hashing. Required outside `dev`; the backend refuses to start without it. |
| `EVALORA_OTP_MAX_ATTEMPTS` | `5` | Maximum OTP requests per email per 15-minute window. |
| `EVALORA_OTP_RESEND_COOLDOWN` | `60` | Resend cooldown in seconds. |
| `EVALORA_BOOTSTRAP_HR_*` | empty | **Dev profile only.** Not needed in production. |
| `EVALORA_DEV_RESET_EMAIL` | empty | **Dev profile only.** Not needed in production. |

### Frontend (build time)

| Variable | Default | Purpose |
|---|---|---|
| `VITE_API_BASE_URL` | `http://localhost:8080/api` | Backend API root. Vite inlines this at build time, so set it before `npm run build`. |

> The frontend fallback exists only for local development. A production build without `VITE_API_BASE_URL` will point at
> localhost and fail in the browser even though the build succeeds.

---

## 2. Profiles

- `application.properties` has **no default** `spring.profiles.active` value.
- `EnvironmentProfileValidator` refuses startup when no explicit environment profile (`dev`, `prod`, `test`, `e2e-capture`, or `e2e-bootstrap`) is active, or when incompatible profiles are combined (e.g. `dev,prod` or `prod,e2e-capture`).
- Local development gets `SPRING_PROFILES_ACTIVE=dev` from the untracked `.env` file (see `.env.example`).
- Production **must** set `SPRING_PROFILES_ACTIVE=prod` (or `prod,gmail`).
- `BootstrapHrSeeder` and `DevPasswordResetController` are `@Profile("dev")`, and `SecurityConfig` only permits `POST /api/auth/dev-reset-password` when `dev` is active and `prod` is not.
- The tests `BootstrapHrSeederNotDevIntegrationTest`, `BootstrapHrSeederDevIntegrationTest`, `EnvironmentProfileValidatorTest`, and `HrRegistrationHardeningIntegrationTest` prove this behavior.
- Email provider selection is mutually exclusive:
  - `prod,gmail` → `GmailEmailService` (SMTP with a Google App Password).
  - `prod` (without `gmail`) → `BrevoEmailService`.
  - `e2e-capture` → `E2eCaptureEmailService`, unchanged and never Gmail.
  - `dev` → the existing provider (Brevo unless `gmail` is added).

---

## 3. CORS

- Controlled by `evalora.cors.allowed-origins`, bound from `EVALORA_CORS_ALLOWED_ORIGINS`.
- Default: `http://localhost:5173` (local Vite).
- Multiple origins are comma-separated: `https://app.example.com,https://admin.example.com`.
- `*` and wildcard patterns such as `https://*.example.com` are rejected at startup.
- Credentials are disabled; the JWT travels in the `Authorization` header, not a cookie.

---

### 3.1 Activation links and testing from a phone (LAN)

Activation emails contain a link built from `EVALORA_FRONTEND_URL`, not from the
request host. The value must therefore be an origin the **recipient's device**
can reach:

- **Same laptop** — the default `http://localhost:5173` is fine.
- **Phone on the same Wi-Fi** — `localhost` resolves to the phone itself and will
  fail. Set the laptop's LAN IPv4 address instead, and allow the same origin in
  CORS:
  ```dotenv
  EVALORA_FRONTEND_URL=http://192.168.x.x:5173
  EVALORA_CORS_ALLOWED_ORIGINS=http://192.168.x.x:5173
  ```
  Find the address with `ipconfig` (the IPv4 address of the active Wi-Fi adapter).
  Start Vite with `npm run dev -- --host` so it listens on the LAN, not only on
  loopback. When using Vite rather than the Compose/Nginx frontend, configure
  `VITE_API_BASE_URL=http://<laptop-ipv4>:8080/api` before starting Vite, and
  ensure the backend port is reachable on the laptop. The Compose/Nginx
  frontend uses its same-origin `/api` proxy instead.
- **Windows Firewall** — the first time Vite/Node listens on a LAN address,
  Windows may block inbound connections. Allow Node.js on **Private networks**
  (Windows Defender Firewall → Allow an app through firewall), or add an inbound
  rule for TCP 5173. Never open the port to public networks for this.
- The CORS origin and the activation-link origin must be identical; otherwise the
  page loads but its API calls are rejected.
- Use the frontend at the origin root. The link builder preserves a path prefix
  in generated URLs, but the current React router and Nginx configuration are
  root-mounted and do not support hosting Evalora under a context path.

### 3.2 Public deployment

For real users, set both values to the public HTTPS frontend origin, for example
`https://app.example.com`. Never ship `localhost` or a LAN address to production,
because recipients on other networks cannot reach it. Keep the frontend and API
on HTTPS; the activation token travels in the query string and must not be sent
over plain HTTP.

### 3.3 Email deliverability (SPF, DKIM, DMARC)

Activation and password-reset emails are sent by the configured provider. To keep
them out of spam and make links trustworthy:

- **SPF** — publish a TXT record on the sending domain that authorizes the
  provider (e.g. `v=spf1 include:_spf.google.com ~all` for Gmail, or the Brevo
  include). Only one SPF record per domain.
- **DKIM** — enable signing in the provider and publish the DKIM TXT record it
  generates under `selector._domainkey`.
- **DMARC** — start with `v=DMARC1; p=none; rua=mailto:dmarc@example.com` to
  collect reports, then move to `quarantine`/`reject` once alignment is verified.
- The `EVALORA_MAIL_FROM_ADDRESS` domain must match the authenticated sender and
  the SPF/DKIM domain, or deliverability suffers.

---

## 4. Port binding

`server.port=${PORT:8080}`:

- Locally the app binds to `8080`.
- On Render (or any host that injects `PORT`) it binds to the injected value.
- Do not hardcode a platform port in a Dockerfile or manifest.

---

## 5. Flyway migrations

- Canonical SQL lives in `database/migrations` (`V1`–`V12`).
- V9 widens `employees.department` to `VARCHAR(150)`, adds `EXPIRED` status and nullable `password_hash` for scrubbing on `hr_registration_requests`, adds `rate_limit_buckets`, and adds `email_outbox_messages`.
- The Maven build copies `database/migrations/*.sql` to `db/migration` inside the jar.
- Local default: `filesystem:../database/migrations` (run from `backend/`).
- Container/Render: set `MIGRATIONS_LOCATION=classpath:db/migration` to use the packaged copy, or mount an external
  directory and point at `filesystem:/abs/path`.
- For Neon PostgreSQL, use the **direct (non-pooled)** endpoint whenever Flyway executes at startup (advisory locks require session affinity).
- `spring.flyway.fail-on-missing-locations=true` makes a missing location a startup failure instead of a silent skip.
- `spring.jpa.hibernate.ddl-auto=validate` ensures Hibernate never changes the schema.
- Do not edit or rename an applied migration; add a new version.

---

## 6. Docker requirements

The repository Dockerfiles follow these rules:

1. Use a Java **21** base image (`eclipse-temurin:21-jre`).
2. Build with the Maven wrapper and JDK 21.
3. Use the packaged migrations (`MIGRATIONS_LOCATION=classpath:db/migration`) or copy `database/migrations` into the
   image and set an absolute `filesystem:` location.
4. Expose the port from `PORT`/`8080`; do not hardcode Render's port.
5. Run as a non-root user.
6. Pass secrets at runtime (`DB_*`, `JWT_SECRET`, `SPRING_PROFILES_ACTIVE`, `EVALORA_CORS_ALLOWED_ORIGINS`).
7. Never `COPY .env`.
8. Add a `.dockerignore` for `.env`, `.env.*`, `.git`, `node_modules`, `target`, `dist`, and editor folders.
9. Add a health check (Actuator `/actuator/health` is available).

---

## 7. Jenkins / CI requirements

1. JDK **21** (`JAVA_HOME` must not point at 17).
2. Node **20.19+**, **22.12+**, or newer.
3. Backend: `cd backend && ./mvnw -B clean verify` (or `package`).
4. Frontend: `cd frontend && npm ci && npm run lint && npm test && npm run build`.
5. Inject `VITE_API_BASE_URL` at build time.
6. Store `DB_*`, `JWT_SECRET`, and deploy tokens in credentials; never echo them.
7. Do not run production migrations from pull-request builds.
8. Archive the backend jar, frontend `dist/`, and test reports.

---

## 8. Render requirements

1. Backend web service on Java 21 or the Docker image.
2. Bind to Render's `PORT` (already supported by `server.port=${PORT:8080}`).
3. Provision Render PostgreSQL and set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` from its connection details.
4. Set a fresh `JWT_SECRET`.
5. Set `SPRING_PROFILES_ACTIVE=prod`. On Render Free use `EVALORA_EMAIL_ENABLED=true`, a secret `BREVO_API_KEY` and a verified `EVALORA_MAIL_FROM_ADDRESS`. See the [Render email setup](DEPLOYMENT_VERCEL_RENDER_NEON.md#2-brevo-transactional-email-on-render-free).
6. Set `MIGRATIONS_LOCATION=classpath:db/migration` (packaged copy) or point at a mounted migrations folder.
7. Set `EVALORA_CORS_ALLOWED_ORIGINS` to the deployed frontend URL.
8. Deploy `frontend/dist` as a static site; build it with `VITE_API_BASE_URL` set to the backend's public URL.
9. Health check: `/actuator/health`.

---

## 9. Secret protection

- `.gitignore` ignores `.env`, `.env.*`, and `*.env`, while explicitly keeping `.env.example` visible.
- The local `.env` contains real values and must never be committed.
- `.env.example` contains placeholders only.
- Test properties use an in-memory H2 database and a clearly labelled test-only JWT secret.
- Before the first commit, run `git status --ignored` and confirm `.env` is not staged.

---

## 10. Process-local OTP limitation and proposed persistent storage

Password-reset OTPs and OTP rate-limit counters inside `PasswordService` are currently held in process-local `ConcurrentHashMap` instances:

- **Single-instance assumption:** OTPs issued by one backend replica cannot be verified by another replica.
- **Restart volatility:** All pending OTPs and OTP rate-limit counters are lost on backend restart/redeploy.
- **Memory bounds:** Entries are cleared on successful verification, expiry lookup, or max failed attempts, but an unverified burst from many addresses can grow the map until the next lookup/restart.

**Current mitigations:**
- Password-reset OTPs are HMAC-SHA256 hashed using `EVALORA_OTP_PEPPER` (required outside `dev`), expire in 10 minutes, allow at most 5 failed attempts, and invalidate old OTPs per user.
- Public HR registration rate limits already use persistent PostgreSQL storage (`rate_limit_buckets`, migration `V9`).

**Proposed persistent storage for password-reset OTPs (next hardening pass):**
1. Add a Flyway migration creating `password_reset_otps`:
   - `id`, `user_id` (FK → `users.id ON DELETE CASCADE`), `otp_hmac` (`VARCHAR(64)`), `expires_at`, `used_at`, `failed_attempts`, `created_at`, `updated_at`.
2. Reuse the existing `RateLimitStore` (`rate_limit_buckets`) for OTP request limits and resend cooldowns so limits survive restarts and work across multiple instances.
3. Schedule periodic cleanup of expired/used `password_reset_otps` rows alongside `HrRegistrationMaintenanceService`.
4. Alternatively, back OTPs and OTP counters with Redis (TTL-based atomic keys) if multi-region horizontal scaling is introduced.


## Optional registration and mail controls

The following settings use the application defaults when omitted. Rate limits apply to HR registration and resend requests. Keep scheduling enabled for retries and maintenance. Time units are part of the setting names.

| Variable | Default |
| --- | --- |
| `EVALORA_HR_REG_IP_PER_HOUR` | `10` |
| `EVALORA_HR_REG_IP_PER_DAY` | `30` |
| `EVALORA_HR_REG_EMAIL_PER_HOUR` | `3` |
| `EVALORA_HR_REG_EMAIL_PER_DAY` | `5` |
| `EVALORA_HR_RESEND_COOLDOWN_SECONDS` | `60` |
| `EVALORA_HR_RESEND_IP_PER_HOUR` | `15` |
| `EVALORA_HR_RESEND_IP_PER_DAY` | `50` |
| `EVALORA_HR_RESEND_EMAIL_PER_HOUR` | `5` |
| `EVALORA_HR_RESEND_EMAIL_PER_DAY` | `10` |
| `EVALORA_EMAIL_OUTBOX_ASYNC` | `true` |
| `EVALORA_EMAIL_OUTBOX_MAX_ATTEMPTS` | `5` |
| `EVALORA_EMAIL_OUTBOX_RETRY_DELAY_MS` | `60000` |
| `EVALORA_EMAIL_OUTBOX_INITIAL_BACKOFF_SECONDS` | `60` |
| `EVALORA_HR_REG_RETENTION_DAYS` | `90` |
| `EVALORA_HR_REG_PENDING_APPROVAL_MAX_DAYS` | `30` |
| `EVALORA_SCHEDULING_ENABLED` | `true` |
| `EVALORA_MAINTENANCE_ENABLED` | `true` |
