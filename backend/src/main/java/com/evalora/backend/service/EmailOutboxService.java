package com.evalora.backend.service;

import com.evalora.backend.dto.EmailOutboxSummaryResponse;
import com.evalora.backend.entity.EmailOutboxMessage;
import com.evalora.backend.entity.HrRegistrationRequest;
import com.evalora.backend.entity.enums.EmailOutboxStatus;
import com.evalora.backend.entity.enums.EmailOutboxType;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import com.evalora.backend.exception.HrApiException;
import com.evalora.backend.exception.HrErrorType;
import com.evalora.backend.repository.EmailOutboxMessageRepository;
import com.evalora.backend.repository.HrRegistrationRequestRepository;
import com.evalora.backend.util.ActivationLinkBuilder;
import com.evalora.backend.util.PasswordResetTokenUtil;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Durable outbox for HR registration emails.
 *
 * <p>Records provider handoff status honestly ({@link EmailOutboxStatus#ACCEPTED}
 * means the provider accepted the request, not that inbox delivery is guaranteed),
 * supports scheduled and manual HR retries, and never stores or logs raw
 * verification tokens, passwords, or SMTP credentials.</p>
 *
 * <p>For verification emails, the token is rotated inside the dispatch
 * transaction and only committed if the provider accepts the message. If the
 * provider fails, the transaction rolls back so the previously valid token is
 * preserved.</p>
 */
@Service
public class EmailOutboxService {

    private static final Logger log = LoggerFactory.getLogger(EmailOutboxService.class);
    private static final int MAX_BACKOFF_EXPONENT = 6;

    private final EmailOutboxMessageRepository outboxRepository;
    private final HrRegistrationRequestRepository registrationRepository;
    private final EmailService emailService;
    private final TransactionTemplate requiresNewTx;
    private final String frontendBaseUrl;
    private final boolean asyncDispatch;
    private final int maxAttempts;
    private final long initialBackoffSeconds;
    private final ExecutorService executor;

    public EmailOutboxService(
            EmailOutboxMessageRepository outboxRepository,
            HrRegistrationRequestRepository registrationRepository,
            EmailService emailService,
            PlatformTransactionManager transactionManager,
            @Value("${evalora.frontend.base-url}") String frontendBaseUrl,
            @Value("${evalora.email.outbox.async:true}") boolean asyncDispatch,
            @Value("${evalora.email.outbox.max-attempts:5}") int maxAttempts,
            @Value("${evalora.email.outbox.initial-backoff-seconds:60}") long initialBackoffSeconds) {
        this.outboxRepository = outboxRepository;
        this.registrationRepository = registrationRepository;
        this.emailService = emailService;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        ActivationLinkBuilder.validateBaseUrl(frontendBaseUrl);
        this.frontendBaseUrl = frontendBaseUrl.trim();
        this.asyncDispatch = asyncDispatch;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.initialBackoffSeconds = Math.max(1L, initialBackoffSeconds);
        this.executor = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "evalora-email-outbox");
            thread.setDaemon(true);
            return thread;
        });
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }

    @Transactional
    public EmailOutboxMessage enqueueVerification(HrRegistrationRequest registration) {
        OffsetDateTime now = now();
        EmailOutboxMessage message = new EmailOutboxMessage();
        message.setMessageType(EmailOutboxType.HR_EMAIL_VERIFICATION);
        message.setRegistrationId(registration.getId());
        message.setRecipientEmail(registration.getWorkEmail());
        message.setRecipientName(registration.getFullName());
        message.setOrganizationName(registration.getOrganizationName());
        message.setTargetUrl(null);
        message.setMaxAttempts(maxAttempts);
        message.setNextAttemptAt(now);
        if (!emailService.isEmailEnabled()) {
            message.setStatus(EmailOutboxStatus.SKIPPED_DISABLED);
            message.setLastErrorCode("EMAIL_DISABLED");
            return outboxRepository.saveAndFlush(message);
        }
        message.setStatus(EmailOutboxStatus.PENDING);
        EmailOutboxMessage saved = outboxRepository.saveAndFlush(message);
        scheduleDispatchAfterCommit(saved.getId());
        return saved;
    }

    @Transactional
    public EmailOutboxMessage enqueueApproval(HrRegistrationRequest registration, String loginUrl) {
        return decision(registration, loginUrl, EmailOutboxType.HR_REGISTRATION_APPROVED);
    }

    public EmailOutboxMessage enqueueRejection(HrRegistrationRequest registration) {
        return decision(registration, null, EmailOutboxType.HR_REGISTRATION_REJECTED);
    }

    private EmailOutboxMessage decision(HrRegistrationRequest registration, String loginUrl, EmailOutboxType type) {
        OffsetDateTime now = now();
        EmailOutboxMessage message = new EmailOutboxMessage();
        message.setMessageType(type);
        message.setRegistrationId(registration.getId());
        message.setRecipientEmail(registration.getWorkEmail());
        message.setRecipientName(registration.getFullName());
        message.setOrganizationName(registration.getOrganizationName());
        message.setTargetUrl(loginUrl);
        message.setMaxAttempts(maxAttempts);
        message.setNextAttemptAt(now);
        if (!emailService.isEmailEnabled()) {
            message.setStatus(EmailOutboxStatus.SKIPPED_DISABLED);
            message.setLastErrorCode("EMAIL_DISABLED");
            return outboxRepository.saveAndFlush(message);
        }
        message.setStatus(EmailOutboxStatus.PENDING);
        EmailOutboxMessage saved = outboxRepository.saveAndFlush(message);
        scheduleDispatchAfterCommit(saved.getId());
        return saved;
    }

    @Transactional(readOnly = true)
    public List<EmailOutboxSummaryResponse> list(EmailOutboxStatus status) {
        List<EmailOutboxMessage> rows = status == null
                ? outboxRepository.findAllByOrderByCreatedAtDesc()
                : outboxRepository.findByStatusOrderByCreatedAtDesc(status);
        return rows.stream().map(EmailOutboxService::toSummary).toList();
    }

    @Transactional
    public EmailOutboxSummaryResponse retry(Long messageId) {
        EmailOutboxMessage message = outboxRepository.findByIdForUpdate(messageId)
                .orElseThrow(() -> new HrApiException(
                        HrErrorType.NOT_FOUND, "Email outbox message not found."));
        if (message.getStatus() == EmailOutboxStatus.ACCEPTED) {
            throw new HrApiException(
                    HrErrorType.CONFLICT, "This email was already accepted by the provider.");
        }
        if (message.getStatus() == EmailOutboxStatus.PENDING && message.getLastErrorCode() == null) {
            throw new HrApiException(HrErrorType.CONFLICT, "This email is already queued for delivery.");
        }
        if (message.getStatus() == EmailOutboxStatus.CANCELLED) {
            throw new HrApiException(
                    HrErrorType.CONFLICT, "This email was cancelled and cannot be retried.");
        }
        if (!emailService.isEmailEnabled()) {
            message.setStatus(EmailOutboxStatus.SKIPPED_DISABLED);
            message.setLastErrorCode("EMAIL_DISABLED");
            return toSummary(outboxRepository.saveAndFlush(message));
        }

        message.setStatus(EmailOutboxStatus.PENDING);
        message.setAttemptCount(0);
        message.setNextAttemptAt(now());
        message.setLastErrorCode(null);
        EmailOutboxMessage saved = outboxRepository.saveAndFlush(message);
        scheduleDispatchAfterCommit(saved.getId());
        return toSummary(saved);
    }

    @Scheduled(fixedDelayString = "${evalora.email.outbox.retry-delay-ms:60000}")
    public void processDueMessages() {
        if (!emailService.isEmailEnabled()) {
            return;
        }
        List<Long> dueIds = requiresNewTx.execute(
                status -> outboxRepository.findDuePendingIds(now()));
        if (dueIds == null || dueIds.isEmpty()) {
            return;
        }
        for (Long id : dueIds) {
            dispatchOne(id);
        }
    }

    public void dispatchOne(Long messageId) {
        if (!emailService.isEmailEnabled()) {
            requiresNewTx.executeWithoutResult(status -> {
                EmailOutboxMessage msg = outboxRepository.findByIdForUpdate(messageId).orElse(null);
                if (msg != null && msg.getStatus() == EmailOutboxStatus.PENDING) {
                    msg.setStatus(EmailOutboxStatus.SKIPPED_DISABLED);
                    msg.setLastErrorCode("EMAIL_DISABLED");
                    outboxRepository.saveAndFlush(msg);
                }
            });
            return;
        }

        EmailOutboxMessage snapshot = requiresNewTx.execute(status -> {
            EmailOutboxMessage msg = outboxRepository.findByIdForUpdate(messageId).orElse(null);
            OffsetDateTime claimedAt = now();
            if (msg == null || msg.getStatus() != EmailOutboxStatus.PENDING
                    || msg.getNextAttemptAt().isAfter(claimedAt)) {
                return null;
            }
            // Claim under the row lock before SMTP. The scheduler and after-commit
            // worker can both see the same due ID. A crashed worker releases its
            // claim automatically after five minutes.
            msg.setNextAttemptAt(claimedAt.plusMinutes(5));
            msg.setLastErrorCode(null);
            return outboxRepository.saveAndFlush(msg);
        });
        if (snapshot == null) {
            return;
        }

        try {
            boolean cancelled = Boolean.TRUE.equals(
                    requiresNewTx.execute(status -> sendInTransaction(snapshot, status)));
            if (cancelled) {
                markCancelled(messageId, "REGISTRATION_NOT_PENDING");
            } else {
                markAccepted(messageId);
            }
        } catch (EmailDeliveryException ex) {
            // Never log verification URLs, tokens, or recipient secrets.
            log.error("Email outbox delivery attempt failed for message id={} type={} (code={}).",
                    messageId, snapshot.getMessageType(), "EMAIL_DELIVERY_FAILED");
            markFailure(messageId, "EMAIL_DELIVERY_FAILED");
        } catch (RuntimeException ex) {
            log.error("Email outbox dispatch encountered unexpected failure for message id={} type={} ({}).",
                    messageId, snapshot.getMessageType(), ex.getClass().getSimpleName());
            markFailure(messageId, "DISPATCH_ERROR");
        }
    }

    private boolean sendInTransaction(EmailOutboxMessage snapshot,
                                      org.springframework.transaction.TransactionStatus txStatus) {
        if (snapshot.getMessageType() == EmailOutboxType.HR_EMAIL_VERIFICATION) {
            if (snapshot.getRegistrationId() == null) {
                return true;
            }
            HrRegistrationRequest registration = registrationRepository
                    .findByIdForUpdate(snapshot.getRegistrationId())
                    .orElse(null);
            OffsetDateTime now = now();
            if (registration == null
                    || registration.getStatus() != HrRegistrationStatus.PENDING_EMAIL_VERIFICATION
                    || (registration.getVerificationExpiresAt() != null
                    && !registration.getVerificationExpiresAt().isAfter(now))) {
                return true;
            }

            String rawToken = PasswordResetTokenUtil.generate();
            registration.setVerificationTokenHash(PasswordResetTokenUtil.hash(rawToken));
            registration.setVerificationExpiresAt(now.plus(HrRegistrationService.VERIFICATION_LIFETIME));
            registrationRepository.saveAndFlush(registration);

            String verificationUrl = buildVerificationUrl(rawToken);
            try {
                emailService.sendHrEmailVerificationEmail(
                        registration.getWorkEmail(),
                        registration.getFullName(),
                        verificationUrl,
                        registration.getOrganizationName());
            } catch (EmailDeliveryException ex) {
                // Roll back token rotation so the applicant's previous valid token stays usable.
                txStatus.setRollbackOnly();
                throw ex;
            }
            return false;
        }

        if (snapshot.getMessageType() == EmailOutboxType.HR_REGISTRATION_REJECTED) {
            emailService.sendRejection(snapshot.getRecipientEmail(), snapshot.getRecipientName());
            return false;
        }
        if (snapshot.getMessageType() == EmailOutboxType.HR_REGISTRATION_APPROVED) {
            emailService.sendHrRegistrationApprovedEmail(
                    snapshot.getRecipientEmail(),
                    snapshot.getRecipientName(),
                    snapshot.getTargetUrl());
            return false;
        }

        return true;
    }

    private void markAccepted(Long messageId) {
        requiresNewTx.executeWithoutResult(status -> {
            EmailOutboxMessage msg = outboxRepository.findByIdForUpdate(messageId).orElse(null);
            if (msg == null) {
                return;
            }
            OffsetDateTime now = now();
            msg.setStatus(EmailOutboxStatus.ACCEPTED);
            msg.setAttemptCount(msg.getAttemptCount() + 1);
            msg.setLastAttemptAt(now);
            msg.setAcceptedAt(now);
            msg.setNextAttemptAt(now);
            msg.setLastErrorCode(null);
            outboxRepository.saveAndFlush(msg);
        });
    }

    private void markCancelled(Long messageId, String reasonCode) {
        requiresNewTx.executeWithoutResult(status -> {
            EmailOutboxMessage msg = outboxRepository.findByIdForUpdate(messageId).orElse(null);
            if (msg == null) {
                return;
            }
            msg.setStatus(EmailOutboxStatus.CANCELLED);
            msg.setLastAttemptAt(now());
            msg.setLastErrorCode(reasonCode);
            outboxRepository.saveAndFlush(msg);
        });
    }

    private void markFailure(Long messageId, String errorCode) {
        requiresNewTx.executeWithoutResult(status -> {
            EmailOutboxMessage msg = outboxRepository.findByIdForUpdate(messageId).orElse(null);
            if (msg == null) {
                return;
            }
            OffsetDateTime now = now();
            int nextAttempts = msg.getAttemptCount() + 1;
            msg.setAttemptCount(nextAttempts);
            msg.setLastAttemptAt(now);
            msg.setLastErrorCode(errorCode);
            if (nextAttempts >= msg.getMaxAttempts()) {
                msg.setStatus(EmailOutboxStatus.FAILED);
            } else {
                msg.setStatus(EmailOutboxStatus.PENDING);
                long delaySeconds = initialBackoffSeconds
                        * (1L << Math.min(nextAttempts - 1, MAX_BACKOFF_EXPONENT));
                msg.setNextAttemptAt(now.plusSeconds(delaySeconds));
            }
            outboxRepository.saveAndFlush(msg);
        });
    }

    private void scheduleDispatchAfterCommit(Long messageId) {
        Runnable task = () -> {
            if (asyncDispatch) {
                executor.execute(() -> dispatchOne(messageId));
            } else {
                dispatchOne(messageId);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private String buildVerificationUrl(String rawToken) {
        URI base = ActivationLinkBuilder.validateBaseUrl(frontendBaseUrl);
        String basePath = base.getPath() == null ? "" : base.getPath();
        while (basePath.endsWith("/")) {
            basePath = basePath.substring(0, basePath.length() - 1);
        }
        return UriComponentsBuilder.fromUri(base)
                .replacePath(basePath + "/hr/register/verify")
                .replaceQuery(null)
                .fragment(null)
                .build()
                .encode()
                .toUriString()
                .concat("?token=").concat(rawToken);
    }

    private static EmailOutboxSummaryResponse toSummary(EmailOutboxMessage msg) {
        return new EmailOutboxSummaryResponse(
                msg.getId(),
                msg.getMessageType().name(),
                msg.getRegistrationId(),
                msg.getRecipientEmail(),
                msg.getStatus().name(),
                msg.getAttemptCount(),
                msg.getMaxAttempts(),
                msg.getNextAttemptAt(),
                msg.getLastAttemptAt(),
                msg.getAcceptedAt(),
                msg.getLastErrorCode(),
                msg.getCreatedAt());
    }

    private static OffsetDateTime now() {
        // Match the microsecond precision of PostgreSQL/H2 timestamps so a fresh
        // nextAttemptAt value cannot round up above the immediate claim time.
        return OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    }
}
