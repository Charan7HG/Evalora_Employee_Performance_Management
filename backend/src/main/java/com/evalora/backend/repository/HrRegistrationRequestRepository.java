package com.evalora.backend.repository;

import com.evalora.backend.entity.HrRegistrationRequest;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    List<HrRegistrationRequest> findAllByOrderByCreatedAtDesc();

    List<HrRegistrationRequest> findByStatusOrderByCreatedAtDesc(HrRegistrationStatus status);
}
