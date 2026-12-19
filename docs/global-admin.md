# Global administration

Set both `EVALORA_ADMIN_EMAIL` and `EVALORA_ADMIN_PASSWORD` through the process environment or deployment secret manager for initial startup. Do not commit the password or place it in a tracked file. Use a unique password of at least 12 characters that passes the application password policy. The application stores only its BCrypt hash. Remove both settings after the first successful login. Repeating startup with the same ADMIN identity is safe and does not change its password; a different existing identity, another ADMIN account, or incomplete configuration stops startup. PostgreSQL allows at most one ADMIN row, with no company. Public registration cannot create an ADMIN account.

Visit `/admin/dashboard` to review requests. Confirm the applicant’s authority through a trusted company contact before approving. Email verification proves control of the mailbox only. Approval uses the submitted company name after Unicode NFC normalization, whitespace folding and case folding. For a name collision involving unrelated businesses, reject the request and ask for a distinct legal name. The registration form does not accept company identifiers.

Use `/admin/accounts` to suspend or restore HR access. Both changes invalidate previous sessions. Admin-only outbox operations use `GET /api/admin/email-outbox` and `POST /api/admin/email-outbox/{messageId}/retry`.

## Migration considerations

V10 treats all pre-existing business data as one original workspace. Public approvals cannot automatically join that workspace. Before using this migration anywhere with real data, confirm that existing records belong to a single organization and plan its mapping. A shared legacy dataset containing multiple companies needs a separate ownership review and backfill before rollout.

Login email addresses remain globally unique. Employee codes, KPI names and cycle names are unique within each company. Hibernate applies the workspace filter on entity queries and key lookups. Composite foreign keys reject links across companies. Raw SQL bypasses Hibernate filters, so any future native queries need explicit company predicates.

## Mail

Use the `e2e-capture` profile with a private, disposable `EVALORA_E2E_CAPTURE_DIRECTORY` for local testing. Captured messages contain live verification and activation tokens or OTPs for the test instance. Do not publish them.

The `smtp` profile selects JavaMailSender with authenticated STARTTLS. For a Brevo relay, configure `SMTP_HOST=smtp-relay.brevo.com`, `SMTP_PORT=587`, the relay login in `SMTP_USERNAME`, and the SMTP key in `SMTP_PASSWORD`. Set `EVALORA_EMAIL_ENABLED=true`, a verified `EVALORA_MAIL_FROM_ADDRESS`, and the correct `EVALORA_FRONTEND_URL`. Combine the provider profile with an environment profile. Without an SMTP or capture profile, the existing Brevo HTTP provider uses `BREVO_API_KEY`.

Registration verification and decisions use the retry outbox. Activation and password recovery use the existing direct delivery paths. An accepted message records a provider handoff. Confirm actual receipt separately.
