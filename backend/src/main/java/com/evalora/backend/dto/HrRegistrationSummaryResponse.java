package com.evalora.backend.dto;

import java.time.OffsetDateTime;

/**
 * Safe admin-facing view of a registration request. Never includes the password
 * hash or the verification token hash.
 */
public record HrRegistrationSummaryResponse(
        Long id,
        String fullName,
        String workEmail,
        String organizationName,
        String status,
        OffsetDateTime emailVerifiedAt,
        OffsetDateTime createdAt,
        OffsetDateTime reviewedAt,
        String rejectionReason,
        String emailDeliveryStatus,
        String matchingCompany) {
}
