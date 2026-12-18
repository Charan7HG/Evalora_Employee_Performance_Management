package com.evalora.backend.dto;

import java.time.OffsetDateTime;

/**
 * Operational summary of an outbound HR registration email for HR administrators.
 * Contains no tokens, passwords, or raw provider diagnostics.
 */
public record EmailOutboxSummaryResponse(
        Long id,
        String messageType,
        Long registrationId,
        String recipientEmail,
        String status,
        int attemptCount,
        int maxAttempts,
        OffsetDateTime nextAttemptAt,
        OffsetDateTime lastAttemptAt,
        OffsetDateTime acceptedAt,
        String lastErrorCode,
        OffsetDateTime createdAt) {
}
