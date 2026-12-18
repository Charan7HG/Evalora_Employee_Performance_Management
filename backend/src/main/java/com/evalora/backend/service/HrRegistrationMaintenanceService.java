package com.evalora.backend.service;

import com.evalora.backend.entity.HrRegistrationRequest;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import com.evalora.backend.repository.HrRegistrationRequestRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Scheduled expiration, credential scrubbing, and retention cleanup for HR
 * registration requests and expired rate-limit buckets.
 *
 * <p>Retention policy:</p>
 * <ul>
 *   <li>Unverified requests whose 24-hour verification window elapsed transition
 *       to {@link HrRegistrationStatus#EXPIRED} and immediately have
 *       {@code passwordHash}, {@code verificationTokenHash}, and
 *       {@code verificationExpiresAt} scrubbed.</li>
 *   <li>Verified requests left unreviewed past {@code pendingApprovalMaxDays}
 *       (default 30 days) transition to {@link HrRegistrationStatus#EXPIRED}
 *       and are scrubbed immediately.</li>
 *   <li>Terminal requests ({@code APPROVED}, {@code REJECTED}, {@code EXPIRED})
 *       are purged after {@code retentionDays} (default 90 days). Approved user
 *       accounts are never affected.</li>
 * </ul>
 */
@Service
@ConditionalOnProperty(
        name = "evalora.maintenance.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class HrRegistrationMaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(HrRegistrationMaintenanceService.class);

    private static final Set<HrRegistrationStatus> TERMINAL_STATUSES = EnumSet.of(
            HrRegistrationStatus.APPROVED,
            HrRegistrationStatus.REJECTED,
            HrRegistrationStatus.EXPIRED);

    private final HrRegistrationRequestRepository registrationRepository;
    private final RateLimitStore rateLimitStore;
    private final int retentionDays;
    private final int pendingApprovalMaxDays;

    public HrRegistrationMaintenanceService(
            HrRegistrationRequestRepository registrationRepository,
            RateLimitStore rateLimitStore,
            @Value("${evalora.hr-registration.retention-days:90}") int retentionDays,
            @Value("${evalora.hr-registration.pending-approval-max-days:30}") int pendingApprovalMaxDays) {
        this.registrationRepository = registrationRepository;
        this.rateLimitStore = rateLimitStore;
        this.retentionDays = Math.max(1, retentionDays);
        this.pendingApprovalMaxDays = Math.max(1, pendingApprovalMaxDays);
    }

    @Scheduled(fixedDelayString = "${evalora.hr-registration.maintenance-delay-ms:3600000}")
    @Transactional
    public void runScheduledMaintenance() {
        runMaintenance(OffsetDateTime.now(ZoneOffset.UTC));
    }

    @Transactional
    public MaintenanceReport runMaintenance(OffsetDateTime now) {
        int expiredVerification = 0;
        List<HrRegistrationRequest> staleVerifications =
                registrationRepository.findExpiredPendingVerificationForUpdate(now);
        for (HrRegistrationRequest req : staleVerifications) {
            scrubAndExpire(req);
            expiredVerification++;
        }

        int expiredApproval = 0;
        OffsetDateTime approvalCutoff = now.minusDays(pendingApprovalMaxDays);
        List<HrRegistrationRequest> staleApprovals =
                registrationRepository.findStalePendingApprovalForUpdate(approvalCutoff);
        for (HrRegistrationRequest req : staleApprovals) {
            scrubAndExpire(req);
            expiredApproval++;
        }

        OffsetDateTime purgeCutoff = now.minusDays(retentionDays);
        List<HrRegistrationRequest> toPurge =
                registrationRepository.findTerminalOlderThan(TERMINAL_STATUSES, purgeCutoff);
        int purgedRequests = toPurge.size();
        if (!toPurge.isEmpty()) {
            registrationRepository.deleteAll(toPurge);
        }

        int purgedRateLimits = rateLimitStore.purgeExpired(now.minusDays(1));

        if (expiredVerification > 0 || expiredApproval > 0
                || purgedRequests > 0 || purgedRateLimits > 0) {
            log.info("HR registration maintenance completed: expiredVerification={}, "
                            + "expiredApproval={}, purgedRequests={}, purgedRateLimits={}.",
                    expiredVerification, expiredApproval, purgedRequests, purgedRateLimits);
        }
        return new MaintenanceReport(
                expiredVerification, expiredApproval, purgedRequests, purgedRateLimits);
    }

    public static void scrubCredentials(HrRegistrationRequest request) {
        request.setPasswordHash(null);
        request.setVerificationTokenHash(null);
        request.setVerificationExpiresAt(null);
    }

    private void scrubAndExpire(HrRegistrationRequest request) {
        request.setStatus(HrRegistrationStatus.EXPIRED);
        scrubCredentials(request);
        registrationRepository.saveAndFlush(request);
    }

    public record MaintenanceReport(
            int expiredVerification,
            int expiredApproval,
            int purgedRequests,
            int purgedRateLimits) {
    }
}
