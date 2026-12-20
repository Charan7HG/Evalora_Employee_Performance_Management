# Evalora 2.0 Deployment Guide: Vercel + Render + Neon + Brevo HTTPS API

This guide deploys the three-tier application without modifying any existing
production environment:

| Layer | Platform | Notes |
|---|---|---|
| Frontend (React/Vite) | Vercel | Static SPA, root directory `frontend` |
| Backend (Spring Boot API) | Render Web Service (Docker) | Root directory repository root |
| Database | Neon PostgreSQL (new project) | Flyway runs V1-V12 on first startup |
| Transactional email | Brevo transactional API | HTTPS on port 443 |

All secrets stay in the Render/Vercel dashboards. Never commit `.env` files or
paste secrets into this repository.

---

## 1. Create a fresh Neon PostgreSQL database

1. Create a new Neon project (do not reuse any existing production project).
2. Create a dedicated database and role for Evalora.
3. Copy the Neon connection details and convert them to JDBC format:

```text
DB_URL=jdbc:postgresql://<direct-host>/<database>?sslmode=require
DB_USERNAME=<role>
DB_PASSWORD=<password>
```

**Pooled vs. direct connection guidance (Neon):**
- Use the **direct (non-pooled)** Neon endpoint (`ep-xxx.region.aws.neon.tech`, without `-pooler`) for `DB_URL` on Render when running Flyway migrations at startup. Flyway uses advisory locks and session-level statements that can fail or hang behind PgBouncer transaction pooling.
- If you later separate migrations from runtime traffic and use a **pooled** endpoint (`ep-xxx-pooler.region.aws.neon.tech`) for application queries, keep `sslmode=require` on both URLs and run Flyway against the direct endpoint as a release step. Do not mix pooled and direct instructions in the same service without specifying which one owns Flyway.

The first backend startup applies `database/migrations/V1` through `V12`. No
manual SQL is needed. V10 creates the `companies` table, adds `company_id`
scopes to existing business tables, and adds the `ADMIN` role. Existing data is
assigned to the single `Original workspace` company; review
[`global-admin.md`](global-admin.md#migration-considerations) before running V10
against a multi-company legacy database.
V11 adds job categories to KPIs and cycle employee assignments. V12 stores job categories on employee profiles. Complete missing categories before adding existing employees to new cycles.

---

## 2. Brevo transactional email on Render Free

[Render Free](https://render.com/docs/free) blocks outbound ports 25, 465 and 587.
Use the [Brevo transactional email API](https://developers.brevo.com/docs/send-a-transactional-email)
over HTTPS. Evalora selects this provider when neither the `gmail` nor `smtp` profile is active.

1. In Brevo, verify the sender address and configure the sending domain.
2. Generate a Brevo API key under **SMTP & API** in the API keys section. SMTP keys and Gmail app passwords cannot authenticate API requests.
3. For an existing service, set all of the following together in **Render > Environment** before restarting. Editing the repository alone does not update a running service.

| Variable | Value |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `EVALORA_EMAIL_ENABLED` | `true` |
| `BREVO_API_KEY` | Secret Brevo API key, stored only in the backend environment |
| `EVALORA_MAIL_FROM_ADDRESS` | Sender address verified in Brevo |
| `EVALORA_MAIL_FROM_NAME` | `Evalora` |
| `EVALORA_FRONTEND_URL` | Public HTTPS frontend origin used in verification and activation links |

After restarting, confirm the active profile in the startup log. Check the admin email outbox
before retrying a failed verification. If the registration is still awaiting verification,
retry once and use the newest link. Check Brevo transactional logs for delivery or rejection
and confirm inbox placement. A healthy API alone does not confirm email delivery.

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
| `BREVO_API_KEY` | Brevo transactional API key |
| `EVALORA_MAIL_FROM_ADDRESS` | Verified sender address |
| `EVALORA_ADMIN_EMAIL` | Sole global ADMIN email for initial provisioning (remove after first login) |
| `EVALORA_ADMIN_PASSWORD` | Strong password (12+ chars, policy compliant) for the global ADMIN (remove after first login) |
| `EVALORA_PRODUCTION_HR_EMAIL` | Initial HR admin email (optional recovery path) |
| `EVALORA_PRODUCTION_HR_PASSWORD` | Strong password satisfying the policy |

`EVALORA_ADMIN_EMAIL` and `EVALORA_ADMIN_PASSWORD` create the single global
ADMIN account at startup. That account has no company: it reviews HR access
requests at `/admin/dashboard` and manages HR account access at `/admin/accounts`.
Remove both settings after the first successful login and redeploy. Startup
fails fast on incomplete or conflicting admin configuration. See
[`global-admin.md`](global-admin.md).

`EVALORA_PRODUCTION_HR_PASSWORD` must be at least 8 characters (and at most 72 UTF-8
bytes) with a letter, a number and a special character. It is BCrypt-hashed and
never logged. The production seeder checks whether an HR account already exists
**before** validating bootstrap credentials, so leftover partial variables will
not break restarts once an HR account exists (a warning is logged instead).
After signing in with the initial HR account, safely remove **both**
`EVALORA_PRODUCTION_HR_EMAIL` and `EVALORA_PRODUCTION_HR_PASSWORD` from Render
and redeploy.

Reverse proxy trust: `application-prod.properties` enables
`evalora.http.trust-forwarded-for=true` so Render's `X-Forwarded-For` header is
used for registration rate limiting. Only keep this enabled behind a trusted
reverse proxy that strips or appends client IPs reliably.

Email outbox operations: the global ADMIN can inspect outbound registration
email handoff status (`PENDING`, `ACCEPTED`, `FAILED`, `SKIPPED_DISABLED`,
`CANCELLED`) via `GET /api/admin/email-outbox` and trigger retries with
`POST /api/admin/email-outbox/{id}/retry`. `ACCEPTED` indicates API provider
handoff only, not guaranteed inbox delivery.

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
2. Sign in as the global ADMIN account at `/login` (provisioned with
   `EVALORA_ADMIN_EMAIL` / `EVALORA_ADMIN_PASSWORD`). Keep these credentials
   private; this account approves or declines HR requests.
3. `POST /api/auth/hr-registration/register` (or the public **Register as HR**
   page) sends a verification email through the Brevo HTTPS API.
4. Verifying the email moves the request to `PENDING_APPROVAL`; no account is
   created yet.
5. As the global ADMIN, open `/admin/dashboard` (**Access requests**), verify
   the applicant, approve the request, and confirm the applicant receives the
   approval email and can sign in with the password chosen at registration.
   The new company workspace and HR account appear at `/admin/accounts`.
6. As HR, create a test employee, confirm the activation email link points at
   the Vercel domain, activate the account, and run one assessment/result flow.
7. Test **Forgot password** on `/forgot-password`: confirm the OTP email
   arrives, verify it, set a new password, and confirm the old sessions fail.

---

## 6. Security checklist

- [ ] Neon database is new and separate from any existing environment.
- [ ] No secrets are committed; `.env*` files are untracked.
- [ ] `JWT_SECRET` and `EVALORA_OTP_PEPPER` are unique random values.
- [ ] `EVALORA_CORS_ALLOWED_ORIGINS` lists only explicit HTTPS origins (no `*`).
- [ ] `SPRING_PROFILES_ACTIVE=prod` keeps dev bootstrap/reset beans off (no default profile exists).
- [ ] `EVALORA_ADMIN_EMAIL` and `EVALORA_ADMIN_PASSWORD` are removed after first admin login.
- [ ] Both `EVALORA_PRODUCTION_HR_EMAIL` and `EVALORA_PRODUCTION_HR_PASSWORD` are removed after first account creation.
- [ ] `DB_URL` uses the Neon direct (non-pooled) host with `sslmode=require` while Flyway runs at startup.
- [ ] Vercel security headers (`X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`, HSTS, CSP) are active in `frontend/vercel.json`.
- [ ] Swagger/OpenAPI is disabled by the `prod` profile.
- [ ] Email configuration is verified: startup fails fast when `EVALORA_EMAIL_ENABLED=true` and the Brevo API key is missing or sender uses `.local`.
