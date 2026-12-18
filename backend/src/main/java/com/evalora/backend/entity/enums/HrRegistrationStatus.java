package com.evalora.backend.entity.enums;

/**
 * Lifecycle of a self-service HR access request.
 *
 * <p>Email verification never grants HR privileges by itself. A request must
 * move through PENDING_EMAIL_VERIFICATION -> PENDING_APPROVAL and can only
 * become APPROVED through an explicit action performed by an existing HR
 * administrator.</p>
 */
public enum HrRegistrationStatus {
    PENDING_EMAIL_VERIFICATION,
    PENDING_APPROVAL,
    APPROVED,
    REJECTED,
    EXPIRED
}
