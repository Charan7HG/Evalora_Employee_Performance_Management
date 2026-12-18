package com.evalora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Persistent fixed-window / cooldown rate-limit counter.
 *
 * <p>Backed by PostgreSQL so limits survive restarts and are shared across
 * multiple backend instances.</p>
 */
@Entity
@Table(name = "rate_limit_buckets",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_rate_limit_bucket_key", columnNames = "bucket_key")
        })
@Getter
@Setter
@NoArgsConstructor
public class RateLimitBucket extends BaseEntity {

    @Column(name = "bucket_key", nullable = false, length = 320)
    private String bucketKey;

    @Column(name = "window_start", nullable = false)
    private OffsetDateTime windowStart;

    @Column(name = "window_end", nullable = false)
    private OffsetDateTime windowEnd;

    @Column(name = "request_count", nullable = false)
    private int requestCount;
}
