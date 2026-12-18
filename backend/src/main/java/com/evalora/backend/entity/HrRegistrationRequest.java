package com.evalora.backend.entity;

import com.evalora.backend.entity.enums.HrRegistrationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;

/**
 * A self-service HR registration request.
 *
 * <p>The password is hashed with BCrypt before it is stored and the email
 * verification token is stored only as a SHA-256 hash. An approved request
 * creates a normal {@link User} with role HR; until that explicit approval no
 * account exists and no HR privilege is granted.</p>
 */
@Entity
@Table(name = "hr_registration_requests")
@Getter
@Setter
@NoArgsConstructor
public class HrRegistrationRequest extends BaseEntity {

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "work_email", nullable = false, length = 255)
    private String workEmail;

    @Column(name = "organization_name", nullable = false, length = 150)
    private String organizationName;

    /** BCrypt hash only - the plain password is never stored or logged. Scrubbed on terminal states. */
    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 40)
    private HrRegistrationStatus status = HrRegistrationStatus.PENDING_EMAIL_VERIFICATION;

    @Column(name = "verification_token_hash", length = 64)
    private String verificationTokenHash;

    @Column(name = "verification_expires_at")
    private OffsetDateTime verificationExpiresAt;

    @Column(name = "email_verified_at")
    private OffsetDateTime emailVerifiedAt;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;
}
