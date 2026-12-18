package com.evalora.backend.repository;

import com.evalora.backend.entity.EmailOutboxMessage;
import com.evalora.backend.entity.enums.EmailOutboxStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface EmailOutboxMessageRepository extends JpaRepository<EmailOutboxMessage, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from EmailOutboxMessage m where m.id = :id")
    Optional<EmailOutboxMessage> findByIdForUpdate(@Param("id") Long id);

    List<EmailOutboxMessage> findAllByOrderByCreatedAtDesc();

    List<EmailOutboxMessage> findByStatusOrderByCreatedAtDesc(EmailOutboxStatus status);

    @Query("select m.id from EmailOutboxMessage m "
            + "where m.status = com.evalora.backend.entity.enums.EmailOutboxStatus.PENDING "
            + "and m.nextAttemptAt <= :now "
            + "order by m.nextAttemptAt asc")
    List<Long> findDuePendingIds(@Param("now") OffsetDateTime now);

    Optional<EmailOutboxMessage> findFirstByRegistrationIdOrderByCreatedAtDesc(Long registrationId);
}
