package com.evalora.backend.service;

import com.evalora.backend.entity.RateLimitBucket;
import com.evalora.backend.repository.RateLimitBucketRepository;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Atomic, persistent fixed-window rate-limit store.
 *
 * <p>Each check executes in its own {@code REQUIRES_NEW} transaction so rate-limit
 * increments survive even if the caller's request later fails or rolls back.
 * Insert races on a newly created key are retried cleanly.</p>
 */
@Service
public class RateLimitStore {

    private static final int MAX_RETRIES = 4;

    private final RateLimitBucketRepository repository;
    private final TransactionTemplate requiresNewTx;

    public RateLimitStore(RateLimitBucketRepository repository,
                          PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record RateLimitDecision(boolean allowed, long retryAfterSeconds) {
    }

    public RateLimitDecision consume(String bucketKey, int limit, Duration window) {
        if (limit <= 0 || window.isZero() || window.isNegative()) {
            return new RateLimitDecision(true, 0L);
        }

        RuntimeException lastFailure = null;
        for (int attempt = 0; attempt < MAX_RETRIES; attempt++) {
            try {
                return requiresNewTx.execute(status -> consumeInTransaction(bucketKey, limit, window));
            } catch (DataIntegrityViolationException | CannotAcquireLockException ex) {
                lastFailure = ex;
            }
        }
        throw new IllegalStateException("Unable to update rate-limit bucket safely.", lastFailure);
    }

    public int purgeExpired(OffsetDateTime cutoff) {
        Integer deleted = requiresNewTx.execute(status -> repository.deleteExpiredBefore(cutoff));
        return deleted == null ? 0 : deleted;
    }

    private RateLimitDecision consumeInTransaction(String bucketKey, int limit, Duration window) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        RateLimitBucket bucket = repository.findByBucketKeyForUpdate(bucketKey).orElse(null);

        if (bucket == null) {
            RateLimitBucket created = new RateLimitBucket();
            created.setBucketKey(bucketKey);
            created.setWindowStart(now);
            created.setWindowEnd(now.plus(window));
            created.setRequestCount(1);
            repository.saveAndFlush(created);
            return new RateLimitDecision(true, 0L);
        }

        if (!bucket.getWindowEnd().isAfter(now)) {
            bucket.setWindowStart(now);
            bucket.setWindowEnd(now.plus(window));
            bucket.setRequestCount(1);
            repository.saveAndFlush(bucket);
            return new RateLimitDecision(true, 0L);
        }

        if (bucket.getRequestCount() >= limit) {
            return new RateLimitDecision(false, remainingSeconds(now, bucket.getWindowEnd()));
        }

        bucket.setRequestCount(bucket.getRequestCount() + 1);
        repository.saveAndFlush(bucket);
        return new RateLimitDecision(true, 0L);
    }

    private static long remainingSeconds(OffsetDateTime now, OffsetDateTime windowEnd) {
        long millis = Duration.between(now, windowEnd).toMillis();
        return Math.max(1L, (millis + 999L) / 1000L);
    }
}
