package com.evalora.backend.repository;

import com.evalora.backend.entity.HrRegistrationRequest;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface HrRegistrationRequestRepository extends JpaRepository<HrRegistrationRequest, Long> {

    boolean existsByWorkEmailIgnoreCaseAndStatusIn(String workEmail,
                                                   Collection<HrRegistrationStatus> statuses);

    Optional<HrRegistrationRequest> findFirstByWorkEmailIgnoreCaseAndStatusOrderByCreatedAtDesc(
            String workEmail, HrRegistrationStatus status);

    Optional<HrRegistrationRequest> findByVerificationTokenHash(String verificationTokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from HrRegistrationRequest r where r.verificationTokenHash = :hash")
    Optional<HrRegistrationRequest> findByVerificationTokenHashForUpdate(@Param("hash") String hash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from HrRegistrationRequest r where r.id = :id")
    Optional<HrRegistrationRequest> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from HrRegistrationRequest r "
            + "where lower(r.workEmail) = lower(:email) "
            + "and r.status = com.evalora.backend.entity.enums.HrRegistrationStatus.PENDING_EMAIL_VERIFICATION "
            + "and (r.verificationExpiresAt is null or r.verificationExpiresAt <= :now)")
    List<HrRegistrationRequest> findExpiredPendingVerificationForEmailForUpdate(
            @Param("email") String email, @Param("now") OffsetDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from HrRegistrationRequest r "
            + "where r.status = com.evalora.backend.entity.enums.HrRegistrationStatus.PENDING_EMAIL_VERIFICATION "
            + "and (r.verificationExpiresAt is null or r.verificationExpiresAt <= :now)")
    List<HrRegistrationRequest> findExpiredPendingVerificationForUpdate(
            @Param("now") OffsetDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from HrRegistrationRequest r "
            + "where r.status = com.evalora.backend.entity.enums.HrRegistrationStatus.PENDING_APPROVAL "
            + "and r.updatedAt < :cutoff")
    List<HrRegistrationRequest> findStalePendingApprovalForUpdate(
            @Param("cutoff") OffsetDateTime cutoff);

    @Query("select r from HrRegistrationRequest r "
            + "where r.status in :statuses and r.updatedAt < :cutoff")
    List<HrRegistrationRequest> findTerminalOlderThan(
            @Param("statuses") Collection<HrRegistrationStatus> statuses,
            @Param("cutoff") OffsetDateTime cutoff);

    List<HrRegistrationRequest> findAllByOrderByCreatedAtDesc();

    List<HrRegistrationRequest> findByStatusOrderByCreatedAtDesc(HrRegistrationStatus status);
}
