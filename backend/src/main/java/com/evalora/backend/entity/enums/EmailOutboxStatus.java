package com.evalora.backend.entity.enums;

/**
 * Delivery state for an outbox message.
 *
 * <p>{@link #ACCEPTED} means the configured email provider accepted the handoff
 * without returning an error. It does not guarantee final inbox delivery.</p>
 */
public enum EmailOutboxStatus {
    PENDING,
    ACCEPTED,
    FAILED,
    SKIPPED_DISABLED,
    CANCELLED
}
