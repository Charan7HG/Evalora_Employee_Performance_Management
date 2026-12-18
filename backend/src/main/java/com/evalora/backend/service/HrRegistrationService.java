package com.evalora.backend.service;

import com.evalora.backend.dto.ApproveHrRegistrationRequest;
import com.evalora.backend.dto.HrRegistrationSummaryResponse;
import com.evalora.backend.dto.RegisterHrRequest;
import com.evalora.backend.entity.Employee;
import com.evalora.backend.entity.HrRegistrationRequest;
import com.evalora.backend.entity.User;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import com.evalora.backend.entity.enums.Role;
import com.evalora.backend.entity.enums.StaffStatus;
import com.evalora.backend.exception.HrApiException;
import com.evalora.backend.exception.HrErrorType;
import com.evalora.backend.repository.EmployeeRepository;
import com.evalora.backend.repository.HrRegistrationRequestRepository;
import com.evalora.backend.repository.UserRepository;
import com.evalora.backend.util.ActivationLinkBuilder;
import com.evalora.backend.util.EmailNormalizer;
import com.evalora.backend.util.PasswordPolicy;
import com.evalora.backend.util.PasswordResetTokenUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Self-service HR registration with email verification and explicit approval.
 *
 * <p>Registering never creates a user account and verifying an email never
 * grants HR privileges. Only an existing HR administrator can approve a
 * verified request, at which point an enabled {@link Role#HR} user and its
 * employee profile are created. The password is BCrypt-hashed at registration
 * time and the verification token is stored only as a SHA-256 hash.</p>
 */
@Service
public class HrRegistrationService {

    private static final Logger log = LoggerFactory.getLogger(HrRegistrationService.class);

    static final Duration VERIFICATION_LIFETIME = Duration.ofHours(24);

    public static final String REGISTER_MESSAGE =
            "Registration received. Check your work email for a verification link.";
    public static final String VERIFY_MESSAGE =
            "Email verified. Your registration is now pending approval by an Evalora HR administrator.";
    public static final String INVALID_TOKEN_MESSAGE =
            "This verification link is invalid or has expired.";
    public static final String RESEND_MESSAGE =
            "If a pending registration exists for that email, a new verification link has been sent.";

    private static final Set<HrRegistrationStatus> ACTIVE_STATUSES = EnumSet.of(
            HrRegistrationStatus.PENDING_EMAIL_VERIFICATION,
            HrRegistrationStatus.PENDING_APPROVAL);

    private final HrRegistrationRequestRepository registrationRepository;
    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final String frontendBaseUrl;

    public HrRegistrationService(HrRegistrationRequestRepository registrationRepository,
                                 UserRepository userRepository,
                                 EmployeeRepository employeeRepository,
                                 PasswordEncoder passwordEncoder,
                                 EmailService emailService,
                                 @Value("${evalora.frontend.base-url}") String frontendBaseUrl) {
        this.registrationRepository = registrationRepository;
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
        ActivationLinkBuilder.validateBaseUrl(frontendBaseUrl);
        this.frontendBaseUrl = frontendBaseUrl.trim();
    }

    // ---------------------------------------------------------------- register

    @Transactional
    public HrRegistrationSummaryResponse register(RegisterHrRequest request) {
        if (!Objects.equals(request.password(), request.confirmPassword())) {
            throw invalid("Password and confirmation do not match.");
        }
        if (!PasswordPolicy.isValid(request.password())) {
            throw invalid(PasswordPolicy.MESSAGE);
        }

        String email = EmailNormalizer.normalize(request.workEmail());
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw conflict("An account with this email already exists.");
        }
        if (registrationRepository.existsByWorkEmailIgnoreCaseAndStatusIn(email, ACTIVE_STATUSES)) {
            throw conflict("A registration request for this email is already pending review.");
        }

        String rawToken = PasswordResetTokenUtil.generate();
        OffsetDateTime now = now();

        HrRegistrationRequest registration = new HrRegistrationRequest();
        registration.setFullName(request.fullName());
        registration.setWorkEmail(email);
        registration.setOrganizationName(request.organizationName());
        registration.setPasswordHash(passwordEncoder.encode(request.password()));
        registration.setStatus(HrRegistrationStatus.PENDING_EMAIL_VERIFICATION);
        registration.setVerificationTokenHash(PasswordResetTokenUtil.hash(rawToken));
        registration.setVerificationExpiresAt(now.plus(VERIFICATION_LIFETIME));
        registration = saveRegistration(registration);

        String verificationUrl = buildVerificationUrl(rawToken);
        HrRegistrationRequest saved = registration;
        runAfterCommit(() -> sendVerificationEmailSafely(
                saved.getWorkEmail(), saved.getFullName(), verificationUrl,
                saved.getOrganizationName()));

        return toResponse(registration);
    }

    // ------------------------------------------------------------------ verify

    @Transactional
    public HrRegistrationSummaryResponse verifyEmail(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalid(INVALID_TOKEN_MESSAGE);
        }
        String tokenHash = PasswordResetTokenUtil.hash(rawToken.trim());
        HrRegistrationRequest registration = registrationRepository
                .findByVerificationTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> invalid(INVALID_TOKEN_MESSAGE));

        OffsetDateTime now = now();
        if (registration.getStatus() != HrRegistrationStatus.PENDING_EMAIL_VERIFICATION
                || registration.getVerificationExpiresAt() == null
                || registration.getVerificationExpiresAt().isBefore(now)) {
            throw invalid(INVALID_TOKEN_MESSAGE);
        }

        if (userRepository.existsByEmailIgnoreCase(registration.getWorkEmail())) {
            throw conflict("An account with this email already exists. Please sign in instead.");
        }

        registration.setStatus(HrRegistrationStatus.PENDING_APPROVAL);
        registration.setEmailVerifiedAt(now);
        registration.setVerificationTokenHash(null);
        registration.setVerificationExpiresAt(null);
        registration = registrationRepository.saveAndFlush(registration);
        return toResponse(registration);
    }

    // ------------------------------------------------------------------ resend

    @Transactional
    public void resendVerificationEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return;
        }
        String email = EmailNormalizer.normalize(rawEmail);
        HrRegistrationRequest pending = registrationRepository
                .findFirstByWorkEmailIgnoreCaseAndStatusOrderByCreatedAtDesc(
                        email, HrRegistrationStatus.PENDING_EMAIL_VERIFICATION)
                .orElse(null);
        if (pending == null) {
            // Do not reveal whether an email is registered or pending.
            return;
        }

        HrRegistrationRequest locked = registrationRepository.findByIdForUpdate(pending.getId())
                .orElse(null);
        if (locked == null
                || locked.getStatus() != HrRegistrationStatus.PENDING_EMAIL_VERIFICATION) {
            return;
        }

        String rawToken = PasswordResetTokenUtil.generate();
        locked.setVerificationTokenHash(PasswordResetTokenUtil.hash(rawToken));
        locked.setVerificationExpiresAt(now().plus(VERIFICATION_LIFETIME));
        HrRegistrationRequest saved = registrationRepository.saveAndFlush(locked);

        String verificationUrl = buildVerificationUrl(rawToken);
        runAfterCommit(() -> sendVerificationEmailSafely(
                saved.getWorkEmail(), saved.getFullName(), verificationUrl,
                saved.getOrganizationName()));
    }

    // -------------------------------------------------------------------- list

    @Transactional(readOnly = true)
    public List<HrRegistrationSummaryResponse> list(HrRegistrationStatus status) {
        List<HrRegistrationRequest> requests = status == null
                ? registrationRepository.findAllByOrderByCreatedAtDesc()
                : registrationRepository.findByStatusOrderByCreatedAtDesc(status);
        return requests.stream().map(HrRegistrationService::toResponse).toList();
    }

    // ----------------------------------------------------------------- approve

    @Transactional
    public HrRegistrationSummaryResponse approve(Long registrationId,
                                                 ApproveHrRegistrationRequest request,
                                                 Long reviewerUserId) {
        HrRegistrationRequest registration = registrationRepository
                .findByIdForUpdate(registrationId)
                .orElseThrow(() -> new HrApiException(
                        HrErrorType.NOT_FOUND, "Registration request not found."));

        if (registration.getStatus() == HrRegistrationStatus.APPROVED
                || registration.getStatus() == HrRegistrationStatus.REJECTED) {
            throw conflict("This registration request has already been reviewed.");
        }
        if (registration.getStatus() != HrRegistrationStatus.PENDING_APPROVAL) {
            throw conflict("The applicant must verify their email address before approval.");
        }

        String email = registration.getWorkEmail();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw conflict("An account with this email already exists.");
        }

        String employeeCode = resolveEmployeeCode(request == null ? null : request.employeeCode(),
                registrationId);

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(registration.getPasswordHash());
        user.setRole(Role.HR);
        user.setEnabled(true);
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw conflict("An account with this email already exists.");
        }

        Employee employee = new Employee();
        employee.setUser(user);
        employee.setEmployeeCode(employeeCode);
        employee.setFullName(registration.getFullName());
        employee.setDepartment(trimToNull(registration.getOrganizationName()));
        employee.setDesignation("HR");
        employee.setStatus(StaffStatus.ACTIVE);
        try {
            employeeRepository.saveAndFlush(employee);
        } catch (DataIntegrityViolationException ex) {
            throw conflict("An employee with this code already exists.");
        }

        OffsetDateTime now = now();
        registration.setStatus(HrRegistrationStatus.APPROVED);
        registration.setReviewedBy(reviewerUserId);
        registration.setReviewedAt(now);
        registration.setVerificationTokenHash(null);
        registration.setVerificationExpiresAt(null);
        registration = registrationRepository.saveAndFlush(registration);

        String recipient = registration.getWorkEmail();
        String recipientName = registration.getFullName();
        String loginUrl = buildFrontendUrl("/login");
        runAfterCommit(() -> sendApprovalEmailSafely(recipient, recipientName, loginUrl));

        return toResponse(registration);
    }

    // ------------------------------------------------------------------ reject

    @Transactional
    public HrRegistrationSummaryResponse reject(Long registrationId,
                                                String reason,
                                                Long reviewerUserId) {
        HrRegistrationRequest registration = registrationRepository
                .findByIdForUpdate(registrationId)
                .orElseThrow(() -> new HrApiException(
                        HrErrorType.NOT_FOUND, "Registration request not found."));

        if (registration.getStatus() == HrRegistrationStatus.APPROVED
                || registration.getStatus() == HrRegistrationStatus.REJECTED) {
            throw conflict("This registration request has already been reviewed.");
        }

        registration.setStatus(HrRegistrationStatus.REJECTED);
        registration.setReviewedBy(reviewerUserId);
        registration.setReviewedAt(now());
        registration.setRejectionReason(trimToNull(reason));
        registration.setVerificationTokenHash(null);
        registration.setVerificationExpiresAt(null);
        registration = registrationRepository.saveAndFlush(registration);
        return toResponse(registration);
    }

    // ---------------------------------------------------------------- helpers

    private String resolveEmployeeCode(String requestedCode, Long registrationId) {
        String requested = trimToNull(requestedCode);
        if (requested != null) {
            if (employeeRepository.existsByEmployeeCodeIgnoreCase(requested)) {
                throw conflict("An employee with this code already exists.");
            }
            return requested;
        }

        String base = "HR-" + String.format("%04d", registrationId);
        if (!employeeRepository.existsByEmployeeCodeIgnoreCase(base)) {
            return base;
        }
        for (int suffix = 2; suffix < 100; suffix++) {
            String candidate = base + "-" + suffix;
            if (!employeeRepository.existsByEmployeeCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        throw conflict("Unable to allocate an employee code. Please supply one explicitly.");
    }

    private HrRegistrationRequest saveRegistration(HrRegistrationRequest registration) {
        try {
            return registrationRepository.saveAndFlush(registration);
        } catch (DataIntegrityViolationException ex) {
            throw conflict("A registration request for this email is already pending review.");
        }
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private void sendVerificationEmailSafely(String recipientEmail, String recipientName,
                                             String verificationUrl, String organizationName) {
        if (!emailService.isEmailEnabled()) {
            log.info("Email delivery is disabled; HR verification email was not sent.");
            return;
        }
        try {
            emailService.sendHrEmailVerificationEmail(
                    recipientEmail, recipientName, verificationUrl, organizationName);
        } catch (EmailDeliveryException ex) {
            // The registration is already committed. Never log the token or URL.
            log.error("HR verification email delivery failed; the request remains pending "
                    + "email verification and the applicant can request a new link.");
        }
    }

    private void sendApprovalEmailSafely(String recipientEmail, String recipientName,
                                         String loginUrl) {
        if (!emailService.isEmailEnabled()) {
            log.info("Email delivery is disabled; HR approval email was not sent.");
            return;
        }
        try {
            emailService.sendHrRegistrationApprovedEmail(recipientEmail, recipientName, loginUrl);
        } catch (EmailDeliveryException ex) {
            log.error("HR approval email delivery failed; the approved HR account was created.");
        }
    }

    private String buildVerificationUrl(String rawToken) {
        return buildFrontendUrl("/hr/register/verify")
                .concat("?token=").concat(rawToken);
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

    private static HrRegistrationSummaryResponse toResponse(HrRegistrationRequest request) {
        return new HrRegistrationSummaryResponse(
                request.getId(),
                request.getFullName(),
                request.getWorkEmail(),
                request.getOrganizationName(),
                request.getStatus().name(),
                request.getEmailVerifiedAt(),
                request.getCreatedAt(),
                request.getReviewedAt(),
                request.getRejectionReason());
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
