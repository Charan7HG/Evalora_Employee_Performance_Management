package com.evalora.backend.entity;

import com.evalora.backend.entity.enums.EmailOutboxStatus;
import com.evalora.backend.entity.enums.EmailOutboxType;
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
 * Durable record of outbound HR registration emails.
 *
 * <p>Raw verification tokens, passwords, OTPs, and provider credentials are
 * never stored here.</p>
 */
@Entity
@Table(name = "email_outbox_messages")
@Getter
@Setter
@NoArgsConstructor
public class EmailOutboxMessage extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "message_type", nullable = false, length = 40)
    private EmailOutboxType messageType;

    @Column(name = "registration_id")
    private Long registrationId;

    @Column(name = "recipient_email", nullable = false, length = 255)
    private String recipientEmail;

    @Column(name = "recipient_name", nullable = false, length = 150)
    private String recipientName;

    @Column(name = "organization_name", length = 150)
    private String organizationName;

    /** Public non-secret URL only (e.g. login URL). Always null for verification emails. */
    @Column(name = "target_url", length = 1000)
    private String targetUrl;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 30)
    private EmailOutboxStatus status = EmailOutboxStatus.PENDING;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts = 5;

    @Column(name = "next_attempt_at", nullable = false)
    private OffsetDateTime nextAttemptAt;

    @Column(name = "last_attempt_at")
    private OffsetDateTime lastAttemptAt;

    @Column(name = "accepted_at")
    private OffsetDateTime acceptedAt;

    @Column(name = "last_error_code", length = 100)
    private String lastErrorCode;
}
