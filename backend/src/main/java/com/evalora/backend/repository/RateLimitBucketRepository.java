package com.evalora.backend.repository;

import com.evalora.backend.entity.RateLimitBucket;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface RateLimitBucketRepository extends JpaRepository<RateLimitBucket, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from RateLimitBucket b where b.bucketKey = :bucketKey")
    Optional<RateLimitBucket> findByBucketKeyForUpdate(@Param("bucketKey") String bucketKey);

    @Modifying
    @Query("delete from RateLimitBucket b where b.windowEnd < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") OffsetDateTime cutoff);
}
