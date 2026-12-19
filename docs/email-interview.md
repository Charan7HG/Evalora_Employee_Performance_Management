# How Evalora sends email

## A short interview answer

“React sends an authenticated request or a public registration request to Spring Boot. The backend decides whether an email is appropriate, builds the message and calls an EmailService implementation. With Gmail, JavaMailSender connects to the SMTP server using authentication and STARTTLS. Credentials stay on the server. We save HR registration messages in PostgreSQL before delivery so a failed attempt can be retried. For staff activation and password recovery, we send directly. In end-to-end tests we use a local mailbox and follow the links or enter the OTP to verify the business outcome.”

## What triggers each message?

| Event | What the recipient gets | What unlocks access |
| --- | --- | --- |
| HR requests access | Single-use email verification link, valid for 24 hours | Verification places the request in the global admin queue. It does not create an HR login. |
| Global admin approves or declines | Approval email with a sign-in link, or a rejection notification | Only approval creates the enabled HR account for the reviewed company. |
| HR adds a manager or employee | Activation link with a 24-hour lifetime | The recipient chooses their own password. For employee creation, select an active manager who has already finished activation. |
| User forgets a password | Six-digit OTP valid for 10 minutes | Successful verification returns a reset ticket valid for 15 minutes. The password reset invalidates old sessions. |

## Delivery and reliability

- The local project configuration selects Gmail. The disposable preview overrides it with file capture. It never connects to a real mail server.
- The Gmail and SMTP profiles use JavaMailSender. The SMTP settings default to port 587 with STARTTLS required. The alternative Brevo HTTP provider uses an API key. The SMTP relay uses a separate relay credential.
- For HR verification and decisions, the registration change and outbox entry share a database transaction. Dispatch starts after commit. A scheduled job retries due messages. By default, five attempts are allowed, with delays of about 1, 2, 4 and 8 minutes plus scheduling latency. An administrator can retry failed messages. Provider acceptance alone does not establish inbox delivery.
- Staff activation can be resent by HR. Password recovery requires another OTP request if delivery fails. OTP hashes and request counters are held in application memory. A restart clears them. Multiple backend replicas would need a shared store to preserve verification and throttling across instances.
- Production validation would include a controlled recipient, checking provider events, inbox and spam placement, and testing the public frontend link. Local capture checks the application workflow only.

## Quotas and capacity

| Sender | Published limit | Example maximum over 30 days |
| --- | --- | --- |
| [Personal Gmail](https://support.google.com/mail/answer/22839?hl=en) | Google warns that sending over 500 emails in a day can trigger a block | Around 15,000 |
| [Paid Google Workspace Gmail](https://knowledge.workspace.google.com/admin/gmail/gmail-sending-limits-in-google-workspace) | Generally 2,000 messages per user per rolling 24 hours. Trial accounts have lower limits. | Around 60,000 |
| [Brevo Free](https://help.brevo.com/hc/en-us/articles/208580669-FAQs-What-are-the-limits-of-the-Free-plan) | 300 sends per day | 9,000 |

The examples assume one recipient per message, full daily usage and no other traffic. They are arithmetic estimates, not monthly allowances. The configured profile alone cannot identify the mailbox plan or remaining quota. Recipient restrictions, account status and provider safeguards can reduce capacity. [Paid Brevo plans](https://help.brevo.com/hc/en-us/articles/208589409-About-Brevo-s-pricing-plans) depend on purchased volume.

For example, 50 HR applicants who all receive a verification and decision email consume 100 sends. Add 100 staff activations and 25 password resets for 225 sends before resends. All companies using the same sender share that capacity.

Application throttling is separate. The defaults allow five OTP requests per email per 15 minutes with a 60-second resend cooldown and five incorrect attempts per OTP. HR registration defaults to three requests per address per hour and five per day, with additional IP limits.

## Where to look in the code

- [Mail and retry settings](../backend/src/main/resources/application.properties)
- [SMTP message construction](../backend/src/main/java/com/evalora/backend/service/GmailEmailService.java)
- [HR registration](../backend/src/main/java/com/evalora/backend/service/HrRegistrationService.java)
- [Outbox handling](../backend/src/main/java/com/evalora/backend/service/EmailOutboxService.java)
- [Staff accounts](../backend/src/main/java/com/evalora/backend/service/EmployeeManagementService.java)
- [OTP and activation](../backend/src/main/java/com/evalora/backend/service/PasswordService.java)
