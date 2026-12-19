package com.evalora.backend.service;

import com.evalora.backend.dto.ApproveHrRegistrationRequest;
import com.evalora.backend.dto.HrRegistrationSummaryResponse;
import com.evalora.backend.dto.RegisterHrRequest;
import com.evalora.backend.entity.EmailOutboxMessage;
import com.evalora.backend.entity.Employee;
import com.evalora.backend.entity.Company;
import com.evalora.backend.repository.CompanyRepository;
import com.evalora.backend.security.EvaloraPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import com.evalora.backend.entity.HrRegistrationRequest;
import com.evalora.backend.entity.User;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import com.evalora.backend.entity.enums.Role;
import com.evalora.backend.entity.enums.StaffStatus;
import com.evalora.backend.exception.HrApiException;
import com.evalora.backend.exception.HrErrorType;
import com.evalora.backend.repository.EmailOutboxMessageRepository;
import com.evalora.backend.repository.EmployeeRepository;
import com.evalora.backend.repository.HrRegistrationRequestRepository;
import com.evalora.backend.repository.UserRepository;
import com.evalora.backend.util.ActivationLinkBuilder;
import com.evalora.backend.util.EmailNormalizer;
import com.evalora.backend.util.PasswordPolicy;
import com.evalora.backend.util.PasswordResetTokenUtil;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Self-service HR registration with rate limiting, non-enumerating public
 * responses, durable email outbox dispatch, expiration/scrubbing, and explicit
 * HR approval.
 *
 * <p>Registering never creates a user account and verifying an email never
 * grants HR privileges. Only the platform administrator can approve a
 * verified request, at which point an enabled {@link Role#HR} user and its
 * employee profile are created. The password is BCrypt-hashed at registration
 * time, validated against BCrypt's 72-byte UTF-8 ceiling, and scrubbed once the
 * request reaches a terminal state.</p>
 */
@Service
public class HrRegistrationService {

    static final Duration VERIFICATION_LIFETIME = Duration.ofHours(24);

    public static final String REGISTER_MESSAGE =
            "If eligible, your registration request has been received. Check your work email for verification instructions.";
    public static final String VERIFY_MESSAGE =
            "Email verified. Your registration is now pending approval by the Evalora platform administrator.";
    public static final String INVALID_TOKEN_MESSAGE =
            "This verification link is invalid or has expired.";
    public static final String RESEND_MESSAGE =
            "If a pending registration exists for that email, verification instructions have been queued.";

    private static final Set<HrRegistrationStatus> ACTIVE_STATUSES = EnumSet.of(
            HrRegistrationStatus.PENDING_EMAIL_VERIFICATION,
            HrRegistrationStatus.PENDING_APPROVAL);

    private final HrRegistrationRequestRepository registrationRepository;
    private final CompanyRepository companies;
    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final EmailOutboxMessageRepository outboxRepository;
    private final PasswordEncoder passwordEncoder;
    private final RegistrationAbuseGuard abuseGuard;
    private final EmailOutboxService emailOutboxService;
    private final TransactionTemplate requiresNewTx;
    private final String frontendBaseUrl;

    public HrRegistrationService(CompanyRepository companies,
                                 HrRegistrationRequestRepository registrationRepository,
                                 UserRepository userRepository,
                                 EmployeeRepository employeeRepository,
                                 EmailOutboxMessageRepository outboxRepository,
                                 PasswordEncoder passwordEncoder,
                                 RegistrationAbuseGuard abuseGuard,
                                 EmailOutboxService emailOutboxService,
                                 PlatformTransactionManager transactionManager,
                                 @Value("${evalora.frontend.base-url}") String frontendBaseUrl) {
        this.companies = companies;
        this.registrationRepository = registrationRepository;
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
        this.outboxRepository = outboxRepository;
        this.passwordEncoder = passwordEncoder;
        this.abuseGuard = abuseGuard;
        this.emailOutboxService = emailOutboxService;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        ActivationLinkBuilder.validateBaseUrl(frontendBaseUrl);
        this.frontendBaseUrl = frontendBaseUrl.trim();
    }

    // ---------------------------------------------------------------- register

    public HrRegistrationSummaryResponse register(RegisterHrRequest request, String clientIp) {
        if (!Objects.equals(request.password(), request.confirmPassword())) {
            throw invalid("Password and confirmation do not match.");
        }
        String policyViolation = PasswordPolicy.violationMessage(request.password());
        if (policyViolation != null) {
            throw invalid(policyViolation);
        }

        String email = EmailNormalizer.normalize(request.workEmail());
        abuseGuard.checkRegisterAllowed(clientIp, email);

        // Equalize CPU work across existing/active/new emails to reduce timing leaks.
        String passwordHash = passwordEncoder.encode(request.password());

        try {
            return requiresNewTx.execute(status -> registerInTransaction(request, email, passwordHash));
        } catch (DataIntegrityViolationException ex) {
            if (isActiveEmailConstraintViolation(ex)) {
                // Concurrent duplicate registration: return the same uniform response.
                return uniformPendingResponse(request, email);
            }
            throw new HrApiException(HrErrorType.INVALID_REQUEST,
                    "Unable to submit registration request because a field violates data constraints.");
        }
    }

    private HrRegistrationSummaryResponse registerInTransaction(RegisterHrRequest request,
                                                                String email,
                                                                String passwordHash) {
        OffsetDateTime now = now();
        expireStaleRequestsForEmail(email, now);

        if (userRepository.existsByEmailIgnoreCase(email)) {
            return uniformPendingResponse(request, email);
        }
        if (registrationRepository.existsByWorkEmailIgnoreCaseAndStatusIn(email, ACTIVE_STATUSES)) {
            return uniformPendingResponse(request, email);
        }

        String rawToken = PasswordResetTokenUtil.generate();

        HrRegistrationRequest registration = new HrRegistrationRequest();
        registration.setFullName(request.fullName());
        registration.setWorkEmail(email);
        registration.setOrganizationName(request.organizationName());
        registration.setPasswordHash(passwordHash);
        registration.setStatus(HrRegistrationStatus.PENDING_EMAIL_VERIFICATION);
        registration.setVerificationTokenHash(PasswordResetTokenUtil.hash(rawToken));
        registration.setVerificationExpiresAt(now.plus(VERIFICATION_LIFETIME));
        registration = registrationRepository.saveAndFlush(registration);

        EmailOutboxMessage outbox = emailOutboxService.enqueueVerification(registration);
        return toResponse(registration, outbox.getStatus().name());
    }

    // ------------------------------------------------------------------ verify

    private sealed interface VerifyOutcome permits VerifySuccess, VerifyFailure {
    }

    private record VerifySuccess(HrRegistrationSummaryResponse response) implements VerifyOutcome {
    }

    private record VerifyFailure(HrErrorType errorType, String message) implements VerifyOutcome {
    }

    public HrRegistrationSummaryResponse verifyEmail(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalid(INVALID_TOKEN_MESSAGE);
        }
        String tokenHash = PasswordResetTokenUtil.hash(rawToken.trim());
        VerifyOutcome outcome = requiresNewTx.execute(status -> verifyEmailInTransaction(tokenHash));
        if (outcome instanceof VerifySuccess success) {
            return success.response();
        }
        VerifyFailure failure = (VerifyFailure) outcome;
        throw new HrApiException(failure.errorType(), failure.message());
    }

    private VerifyOutcome verifyEmailInTransaction(String tokenHash) {
        HrRegistrationRequest registration = registrationRepository
                .findByVerificationTokenHashForUpdate(tokenHash)
                .orElse(null);
        if (registration == null) {
            return new VerifyFailure(HrErrorType.INVALID_REQUEST, INVALID_TOKEN_MESSAGE);
        }

        OffsetDateTime now = now();
        if (registration.getStatus() != HrRegistrationStatus.PENDING_EMAIL_VERIFICATION) {
            return new VerifyFailure(HrErrorType.INVALID_REQUEST, INVALID_TOKEN_MESSAGE);
        }
        if (registration.getVerificationExpiresAt() == null
                || !registration.getVerificationExpiresAt().isAfter(now)) {
            // Commits EXPIRED + credential scrub cleanly before returning failure.
            registration.setStatus(HrRegistrationStatus.EXPIRED);
            HrRegistrationMaintenanceService.scrubCredentials(registration);
            registrationRepository.saveAndFlush(registration);
            return new VerifyFailure(HrErrorType.INVALID_REQUEST, INVALID_TOKEN_MESSAGE);
        }

        if (userRepository.existsByEmailIgnoreCase(registration.getWorkEmail())) {
            return new VerifyFailure(HrErrorType.CONFLICT,
                    "An account with this email already exists. Please sign in instead.");
        }

        registration.setStatus(HrRegistrationStatus.PENDING_APPROVAL);
        registration.setEmailVerifiedAt(now);
        registration.setVerificationTokenHash(null);
        registration.setVerificationExpiresAt(null);
        registration = registrationRepository.saveAndFlush(registration);
        return new VerifySuccess(toResponse(registration, latestEmailStatus(registration.getId())));
    }

    // ------------------------------------------------------------------ resend

    @Transactional
    public void resendVerificationEmail(String rawEmail, String clientIp) {
        String email = rawEmail == null ? "" : EmailNormalizer.normalize(rawEmail);
        // Rate limit and cooldown run before DB lookup so unknown and known emails behave alike.
        abuseGuard.checkResendAllowed(clientIp, email);

        if (email.isBlank()) {
            return;
        }

        expireStaleRequestsForEmail(email, now());

        if (userRepository.existsByEmailIgnoreCase(email)) {
            return;
        }

        HrRegistrationRequest pending = registrationRepository
                .findFirstByWorkEmailIgnoreCaseAndStatusOrderByCreatedAtDesc(
                        email, HrRegistrationStatus.PENDING_EMAIL_VERIFICATION)
                .orElse(null);
        if (pending == null) {
            return;
        }

        HrRegistrationRequest locked = registrationRepository.findByIdForUpdate(pending.getId())
                .orElse(null);
        if (locked == null
                || locked.getStatus() != HrRegistrationStatus.PENDING_EMAIL_VERIFICATION) {
            return;
        }

        // Token rotation is deferred to the outbox dispatch transaction so a failed
        // provider call never invalidates the applicant's existing link.
        emailOutboxService.enqueueVerification(locked);
    }

    // -------------------------------------------------------------------- list

    @Transactional(readOnly = true)
    public List<HrRegistrationSummaryResponse> list(HrRegistrationStatus status) {
        requireAdministrator();
        List<HrRegistrationRequest> requests = status == null
                ? registrationRepository.findAllByOrderByCreatedAtDesc()
                : registrationRepository.findByStatusOrderByCreatedAtDesc(status);
        return requests.stream()
                .map(req -> toResponse(req, latestEmailStatus(req.getId())))
                .toList();
    }

    // ----------------------------------------------------------------- approve

    @Transactional
    public HrRegistrationSummaryResponse approve(Long registrationId,
                                                 ApproveHrRegistrationRequest request,
                                                 Long reviewerUserId) {
        if (!requireAdministrator().equals(reviewerUserId)) throw new AccessDeniedException("Invalid reviewer");
        HrRegistrationRequest registration = registrationRepository
                .findByIdForUpdate(registrationId)
                .orElseThrow(() -> new HrApiException(
                        HrErrorType.NOT_FOUND, "Registration request not found."));

        if (registration.getStatus() == HrRegistrationStatus.APPROVED
                || registration.getStatus() == HrRegistrationStatus.REJECTED) {
            throw conflict("This registration request has already been reviewed.");
        }
        if (registration.getStatus() == HrRegistrationStatus.EXPIRED) {
            throw conflict("This registration request has expired and cannot be approved.");
        }
        if (registration.getStatus() != HrRegistrationStatus.PENDING_APPROVAL) {
            throw conflict("The applicant must verify their email address before approval.");
        }
        if (registration.getPasswordHash() == null || registration.getPasswordHash().isBlank()) {
            throw conflict("This registration request has already been scrubbed and cannot be approved.");
        }

        String email = registration.getWorkEmail();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw conflict("An account with this email already exists.");
        }

        var proposed = new Company(registration.getOrganizationName());
        var company = companies.findByNormalizedName(proposed.getNormalizedName())
                .orElseGet(() -> companies.saveAndFlush(proposed));
        String employeeCode = resolveEmployeeCode(request == null ? null : request.employeeCode(),
                registrationId, company.getId());
        User user = new User();
        user.associate(company);
        user.setEmail(email);
        user.setPasswordHash(registration.getPasswordHash());
        user.setRole(Role.HR);
        user.setEnabled(true);
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            if (isConstraint(ex, "ux_users_email_lower", "users_email", "email")) {
                throw conflict("An account with this email already exists.");
            }
            throw new HrApiException(HrErrorType.INVALID_REQUEST,
                    "Unable to create user account because a field violates data constraints.");
        }

        Employee employee = new Employee();
        employee.associate(company);
        employee.setUser(user);
        employee.setEmployeeCode(employeeCode);
        employee.setFullName(registration.getFullName());
        employee.setDepartment(trimToNull(registration.getOrganizationName()));
        employee.setDesignation("HR");
        employee.setStatus(StaffStatus.ACTIVE);
        try {
            employeeRepository.saveAndFlush(employee);
        } catch (DataIntegrityViolationException ex) {
            if (isConstraint(ex, "uq_employees_code", "ux_employees_code_lower", "employee_code")) {
                throw conflict("An employee with this code already exists.");
            }
            if (isConstraint(ex, "uq_employees_user", "user_id")) {
                throw conflict("An employee profile already exists for this account.");
            }
            throw new HrApiException(HrErrorType.INVALID_REQUEST,
                    "Unable to create employee profile because a field violates data constraints.");
        }

        OffsetDateTime now = now();
        registration.setStatus(HrRegistrationStatus.APPROVED);
        registration.setReviewedBy(reviewerUserId);
        registration.setReviewedAt(now);
        HrRegistrationMaintenanceService.scrubCredentials(registration);
        registration = registrationRepository.saveAndFlush(registration);

        String loginUrl = buildFrontendUrl("/login");
        EmailOutboxMessage outbox = emailOutboxService.enqueueApproval(registration, loginUrl);

        return toResponse(registration, outbox.getStatus().name());
    }

    // ------------------------------------------------------------------ reject

    @Transactional
    public HrRegistrationSummaryResponse reject(Long registrationId,
                                                String reason,
                                                Long reviewerUserId) {
        if (!requireAdministrator().equals(reviewerUserId)) throw new AccessDeniedException("Invalid reviewer");
        HrRegistrationRequest registration = registrationRepository
                .findByIdForUpdate(registrationId)
                .orElseThrow(() -> new HrApiException(
                        HrErrorType.NOT_FOUND, "Registration request not found."));

        if (registration.getStatus() == HrRegistrationStatus.APPROVED
                || registration.getStatus() == HrRegistrationStatus.REJECTED) {
            throw conflict("This registration request has already been reviewed.");
        }
        if (registration.getStatus() == HrRegistrationStatus.EXPIRED) {
            throw conflict("This registration request has already expired.");
        }

        if (registration.getStatus() != HrRegistrationStatus.PENDING_APPROVAL) {
            throw conflict("Verify the applicant email before review.");
        }
        registration.setStatus(HrRegistrationStatus.REJECTED);
        registration.setReviewedBy(reviewerUserId);
        registration.setReviewedAt(now());
        registration.setRejectionReason(trimToNull(reason));
        HrRegistrationMaintenanceService.scrubCredentials(registration);
        registration = registrationRepository.saveAndFlush(registration);
        return toResponse(registration, emailOutboxService.enqueueRejection(registration).getStatus().name());
    }

    // ---------------------------------------------------------------- helpers

    private static Long requireAdministrator() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof EvaloraPrincipal principal)
                || principal.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("Global administrator required");
        }
        return principal.getUserId();
    }

    private void expireStaleRequestsForEmail(String email, OffsetDateTime now) {
        List<HrRegistrationRequest> expired =
                registrationRepository.findExpiredPendingVerificationForEmailForUpdate(email, now);
        for (HrRegistrationRequest item : expired) {
            item.setStatus(HrRegistrationStatus.EXPIRED);
            HrRegistrationMaintenanceService.scrubCredentials(item);
            registrationRepository.saveAndFlush(item);
        }
    }

    private String resolveEmployeeCode(String requestedCode, Long registrationId, Long companyId) {
        String requested = trimToNull(requestedCode);
        if (requested != null) {
            if (employeeRepository.existsByCompanyIdAndEmployeeCodeIgnoreCase(companyId, requested)) {
                throw conflict("An employee with this code already exists.");
            }
            return requested;
        }

        String base = "HR-" + String.format("%04d", registrationId);
        if (!employeeRepository.existsByCompanyIdAndEmployeeCodeIgnoreCase(companyId, base)) {
            return base;
        }
        for (int suffix = 2; suffix < 100; suffix++) {
            String candidate = base + "-" + suffix;
            if (!employeeRepository.existsByCompanyIdAndEmployeeCodeIgnoreCase(companyId, candidate)) {
                return candidate;
            }
        }
        throw conflict("Unable to allocate an employee code. Please supply one explicitly.");
    }

    private String latestEmailStatus(Long registrationId) {
        if (registrationId == null) {
            return null;
        }
        return outboxRepository.findFirstByRegistrationIdOrderByCreatedAtDesc(registrationId)
                .map(msg -> msg.getStatus().name())
                .orElse(null);
    }

    private static boolean isActiveEmailConstraintViolation(DataIntegrityViolationException ex) {
        return isConstraint(ex, "ux_hr_registration_active_email", "work_email");
    }

    private static boolean isConstraint(DataIntegrityViolationException ex, String... markers) {
        Throwable cause = ex;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException cve && cve.getConstraintName() != null) {
                String name = cve.getConstraintName().toLowerCase(Locale.ROOT);
                for (String marker : markers) {
                    if (name.contains(marker.toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                }
            }
            String message = cause.getMessage();
            if (message != null) {
                String lower = message.toLowerCase(Locale.ROOT);
                for (String marker : markers) {
                    if (lower.contains(marker.toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                }
            }
            cause = cause.getCause();
        }
        return false;
    }

    private String buildFrontendUrl(String path) {
        URI base = ActivationLinkBuilder.validateBaseUrl(frontendBaseUrl);
        String basePath = base.getPath() == null ? "" : base.getPath();
        while (basePath.endsWith("/")) {
            basePath = basePath.substring(0, basePath.length() - 1);
        }
        return UriComponentsBuilder.fromUri(base)
                .replacePath(basePath + path)
                .replaceQuery(null)
                .fragment(null)
                .build()
                .encode()
                .toUriString();
    }

    private static HrRegistrationSummaryResponse uniformPendingResponse(RegisterHrRequest request,
                                                                          String email) {
        return new HrRegistrationSummaryResponse(
                null,
                request.fullName(),
                email,
                request.organizationName(),
                HrRegistrationStatus.PENDING_EMAIL_VERIFICATION.name(),
                null,
                now(),
                null,
                null,
                null, null);
    }

    private HrRegistrationSummaryResponse toResponse(HrRegistrationRequest request,
                                                            String emailDeliveryStatus) {
        return new HrRegistrationSummaryResponse(
                request.getId(),
                request.getFullName(),
                request.getWorkEmail(),
                request.getOrganizationName(),
                request.getStatus().name(),
                request.getEmailVerifiedAt(),
                request.getCreatedAt(),
                request.getReviewedAt(),
                request.getRejectionReason(),
                emailDeliveryStatus,
                request.getStatus() == HrRegistrationStatus.PENDING_APPROVAL
                        ? companies.findByNormalizedName(new Company(request.getOrganizationName()).getNormalizedName())
                                .map(Company::getName).orElse(null)
                        : null);
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static HrApiException invalid(String message) {
        return new HrApiException(HrErrorType.INVALID_REQUEST, message);
    }

    private static HrApiException conflict(String message) {
        return new HrApiException(HrErrorType.CONFLICT, message);
    }
}
