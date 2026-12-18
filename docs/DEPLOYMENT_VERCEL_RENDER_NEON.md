# Evalora 2.0 Deployment Guide: Vercel + Render + Neon + Brevo SMTP

This guide deploys the three-tier application without modifying any existing
production environment:

| Layer | Platform | Notes |
|---|---|---|
| Frontend (React/Vite) | Vercel | Static SPA, root directory `frontend` |
| Backend (Spring Boot API) | Render Web Service (Docker) | Root directory repository root |
| Database | Neon PostgreSQL (new project) | Flyway runs V1-V8 on first startup |
| Transactional email | Brevo SMTP relay | JavaMailSender + STARTTLS on port 587 |

All secrets stay in the Render/Vercel dashboards. Never commit `.env` files or
paste secrets into this repository.

---

## 1. Create a fresh Neon PostgreSQL database

1. Create a new Neon project (do not reuse any existing production project).
2. Create a dedicated database and role for Evalora.
3. Copy the **pooled** connection details and convert them to JDBC format:

```text
DB_URL=jdbc:postgresql://<host>/<database>?sslmode=require
DB_USERNAME=<role>
DB_PASSWORD=<password>
```

Use a direct (non-pooled) Neon host for Flyway migrations if your plan's pooler
does not support all session features; both hosts use `sslmode=require`.

The first backend startup applies `database/migrations/V1` through `V8`. No
manual SQL is needed, and the migrations are non-destructive.

---

## 2. Brevo SMTP configuration

1. In Brevo, open **SMTP & API → SMTP** and generate an SMTP key.
2. Verify the sender address/domain used in `EVALORA_MAIL_FROM_ADDRESS`.
3. Use these settings in Render:

| Variable | Value |
|---|---|
| `EVALORA_EMAIL_ENABLED` | `true` |
| `EVALORA_SMTP_HOST` | `smtp-relay.brevo.com` |
| `EVALORA_SMTP_PORT` | `587` |
| `EVALORA_SMTP_USERNAME` | Brevo SMTP login (usually the account email or SMTP login shown in Brevo) |
| `EVALORA_SMTP_PASSWORD` | Brevo SMTP key |
| `EVALORA_MAIL_FROM_ADDRESS` | Verified sender address |
| `EVALORA_MAIL_FROM_NAME` | `Evalora` |

The backend also accepts the shorter aliases `SMTP_HOST`, `SMTP_PORT`,
`SMTP_USERNAME`, `SMTP_PASSWORD`, `MAIL_FROM_ADDRESS` and `SMTP_FROM`.
SMTP authentication and STARTTLS are always enabled. The legacy Brevo HTTP API
provider remains available when the `gmail` profile is not active.

---

## 3. Deploy the backend on Render

1. Push the `ui-redesign` branch to GitHub (never push directly to `main`).
2. In Render choose **New → Blueprint** and select the repository/`ui-redesign`
   branch. Render reads `render.yaml` from the repository root.
3. Enter the secret environment variables marked `sync: false`:

| Variable | Description |
|---|---|
| `DB_URL` | Neon JDBC URL with `sslmode=require` |
| `DB_USERNAME` | Neon role |
| `DB_PASSWORD` | Neon password |
| `JWT_SECRET` | Random 32+ byte secret (`openssl rand -hex 32`) |
| `EVALORA_OTP_PEPPER` | Random 32+ byte pepper (required outside `dev`) |
| `EVALORA_FRONTEND_URL` | Vercel production URL, e.g. `https://evalora.vercel.app` |
| `EVALORA_CORS_ALLOWED_ORIGINS` | Same Vercel origin (comma-separated if multiple) |
| `EVALORA_SMTP_USERNAME` | Brevo SMTP login |
| `EVALORA_SMTP_PASSWORD` | Brevo SMTP key |
| `EVALORA_MAIL_FROM_ADDRESS` | Verified sender address |
| `EVALORA_PRODUCTION_HR_EMAIL` | Initial HR admin email (optional recovery path) |
| `EVALORA_PRODUCTION_HR_PASSWORD` | Strong password satisfying the policy |

`EVALORA_PRODUCTION_HR_PASSWORD` must be at least 8 characters with a letter,
a number and a special character. It is BCrypt-hashed and never logged. The
production seeder only creates an HR account when no HR user exists yet. After
the first HR account exists, remove the bootstrap password from Render.

Health check: `GET https://<service>.onrender.com/actuator/health` returns
`{"status":"UP"}`. Do not deploy Spring Boot as a Vercel serverless function.

Render injects `PORT`; the backend binds to `${PORT:8080}` automatically.

---

## 4. Deploy the frontend on Vercel

1. Import the repository into Vercel.
2. Set **Root Directory** to `frontend`.
3. Framework preset: **Vite** (`frontend/vercel.json` sets build command and
   output directory).
4. Add the production environment variable for the **Production** environment
   (and Preview if desired):

```text
VITE_API_BASE_URL=https://<your-render-service>.onrender.com/api
```

5. Deploy the `ui-redesign` branch as a preview first, then promote after
   verification. Never push to `main` as part of this work.

`frontend/vercel.json` rewrites client-side routes to `/index.html` so direct
navigation to `/hr/register`, `/employee/results/:id`, etc. works on refresh.

After Vercel assigns the final domain, update `EVALORA_FRONTEND_URL` and
`EVALORA_CORS_ALLOWED_ORIGINS` on Render to that exact HTTPS origin and redeploy
the backend. Emails and CORS will use that origin.

---

## 5. Post-deploy verification

1. `GET /actuator/health` returns `UP`.
2. Sign in as the initial HR account on the Vercel URL.
3. `POST /api/auth/hr-registration/register` (or the public **Register as HR**
   page) sends a verification email through Brevo SMTP.
4. Verifying the email moves the request to `PENDING_APPROVAL`; no account is
   created yet.
5. As HR, open **HR Access Requests**, approve the request, and confirm the
   applicant can sign in with the password chosen at registration.
6. Create a test employee, confirm the activation email link points at the
   Vercel domain, activate the account, and run one assessment/result flow.

---

## 6. Security checklist

- [ ] Neon database is new and separate from any existing environment.
- [ ] No secrets are committed; `.env*` files are untracked.
- [ ] `JWT_SECRET` and `EVALORA_OTP_PEPPER` are unique random values.
- [ ] `EVALORA_CORS_ALLOWED_ORIGINS` lists only explicit HTTPS origins (no `*`).
- [ ] `SPRING_PROFILES_ACTIVE=prod,gmail` keeps dev bootstrap/reset beans off.
- [ ] Production bootstrap HR password is removed after first account creation.
- [ ] Swagger/OpenAPI is disabled by the `prod` profile.
