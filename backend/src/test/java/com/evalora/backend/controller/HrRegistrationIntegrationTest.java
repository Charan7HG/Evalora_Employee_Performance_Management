package com.evalora.backend.controller;

import com.evalora.backend.entity.EmailOutboxMessage;
import com.evalora.backend.entity.Employee;
import com.evalora.backend.entity.HrRegistrationRequest;
import com.evalora.backend.entity.User;
import com.evalora.backend.entity.enums.EmailOutboxStatus;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import com.evalora.backend.entity.enums.Role;
import com.evalora.backend.repository.EmailOutboxMessageRepository;
import com.evalora.backend.repository.EmployeeRepository;
import com.evalora.backend.repository.HrRegistrationRequestRepository;
import com.evalora.backend.repository.RateLimitBucketRepository;
import com.evalora.backend.repository.UserRepository;
import com.evalora.backend.security.JwtService;
import com.evalora.backend.service.EmailDeliveryException;
import com.evalora.backend.service.EmailService;
import com.evalora.backend.service.HrRegistrationService;
import com.evalora.backend.util.PasswordPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:evalora_hr_registration;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "EVALORA_EMAIL_ENABLED=true",
        "evalora.hr-registration.rate-limit.resend-cooldown-seconds=60"
})
class HrRegistrationIntegrationTest {

    private static final String HR_EMAIL = "admin.hr@evalora.local";
    private static final String HR_PASSWORD = "AdminHr@2026!";
    private static final String APPLICANT_EMAIL = "new.hr@evalora.local";
    private static final String APPLICANT_PASSWORD = "NewHr@2026!";
    private static final String PASSWORD_POLICY_MESSAGE =
            "Password must be at least 8 characters long and contain a letter, a number and a special character.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HrRegistrationRequestRepository registrationRepository;

    @Autowired
    private EmailOutboxMessageRepository outboxRepository;

    @Autowired
    private RateLimitBucketRepository rateLimitBucketRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoSpyBean
    private EmailService emailService;

    private User adminUser;
    private String adminToken;

    @BeforeEach
    void setUp() {
        outboxRepository.deleteAll();
        rateLimitBucketRepository.deleteAll();
        registrationRepository.deleteAll();
        employeeRepository.deleteAll();
        userRepository.deleteAll();
        doNothing().when(emailService).sendHrEmailVerificationEmail(
                anyString(), any(), anyString(), any());
        doNothing().when(emailService).sendHrRegistrationApprovedEmail(
                anyString(), any(), anyString());
        doNothing().when(emailService).sendRejection(anyString(), any());
        clearInvocations(emailService);

        adminUser = new User();
        adminUser.setEmail(HR_EMAIL);
        adminUser.setPasswordHash(new BCryptPasswordEncoder(12).encode(HR_PASSWORD));
        adminUser.setRole(Role.ADMIN);
        adminUser.setEnabled(true);
        adminUser = userRepository.saveAndFlush(adminUser);

        adminToken = jwtService.generateToken(adminUser);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.evalora.backend.service.EmailOutboxService dispatcher;

    @Test
    void concurrentDispatchCannotSendTheSameVerificationTwice() throws Exception {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        org.mockito.Mockito.doAnswer(invocation -> {
            if (calls.incrementAndGet() == 1) {
                Long id = outboxRepository.findAll().getFirst().getId();
                dispatcher.dispatchOne(id);
            }
            return null;
        }).when(emailService).sendHrEmailVerificationEmail(anyString(), any(), anyString(), any());

        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        assertThat(calls.get()).isOne();
        EmailOutboxMessage message = outboxRepository.findAll().getFirst();
        assertThat(message.getStatus()).isEqualTo(EmailOutboxStatus.ACCEPTED);
        assertThat(message.getAttemptCount()).isOne();
    }

    @Test
    void registerStoresHashedPasswordAndTokenWithoutCreatingAnAccount() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_EMAIL_VERIFICATION"))
                .andExpect(jsonPath("$.message").value(HrRegistrationService.REGISTER_MESSAGE));

        HrRegistrationRequest saved = registrationRepository.findAll().getFirst();
        assertThat(saved.getWorkEmail()).isEqualTo(APPLICANT_EMAIL);
        assertThat(saved.getStatus()).isEqualTo(HrRegistrationStatus.PENDING_EMAIL_VERIFICATION);
        assertThat(saved.getPasswordHash()).startsWith("$2");
        assertThat(saved.getPasswordHash()).isNotEqualTo(APPLICANT_PASSWORD);
        assertThat(passwordEncoder.matches(APPLICANT_PASSWORD, saved.getPasswordHash())).isTrue();
        assertThat(saved.getVerificationTokenHash()).hasSize(64);
        assertThat(saved.getVerificationExpiresAt())
                .isAfter(OffsetDateTime.now(ZoneOffset.UTC).plusHours(23));
        assertThat(saved.getEmailVerifiedAt()).isNull();

        // Outbox records provider handoff as ACCEPTED without storing raw token.
        EmailOutboxMessage outbox = outboxRepository.findAll().getFirst();
        assertThat(outbox.getStatus()).isEqualTo(EmailOutboxStatus.ACCEPTED);
        assertThat(outbox.getTargetUrl()).isNull();

        // No account and no HR privilege exists until explicit approval.
        assertThat(userRepository.existsByEmailIgnoreCase(APPLICANT_EMAIL)).isFalse();
        assertThat(userRepository.existsByRole(Role.ADMIN)).isTrue();
        assertThat(userRepository.findAll()).hasSize(1);

        String url = captureVerificationUrl();
        assertThat(url).startsWith("http://localhost:15173/hr/register/verify?token=");
        assertThat(url).doesNotContain(saved.getVerificationTokenHash());
    }

    @Test
    void registerValidatesPasswordPolicyAndReturnsUniformResponsesForDuplicates() throws Exception {
        mockMvc.perform(post("/api/auth/hr-registration/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "New HR",
                                "workEmail", APPLICANT_EMAIL,
                                "organizationName", "Evalora",
                                "password", APPLICANT_PASSWORD,
                                "confirmPassword", "Different@2026!"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Password and confirmation do not match."));

        mockMvc.perform(post("/api/auth/hr-registration/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "New HR",
                                "workEmail", APPLICANT_EMAIL,
                                "organizationName", "Evalora",
                                "password", "weak",
                                "confirmPassword", "weak"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PASSWORD_POLICY_MESSAGE));

        String overlongPassword = "a".repeat(71) + "1!";
        mockMvc.perform(post("/api/auth/hr-registration/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "New HR",
                                "workEmail", APPLICANT_EMAIL,
                                "organizationName", "Evalora",
                                "password", overlongPassword,
                                "confirmPassword", overlongPassword))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PasswordPolicy.MAX_LENGTH_MESSAGE));

        // B5: existing account email receives uniform 201 with NO email sent.
        mockMvc.perform(registerRequest(HR_EMAIL))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_EMAIL_VERIFICATION"))
                .andExpect(jsonPath("$.message").value(HrRegistrationService.REGISTER_MESSAGE));
        verify(emailService, never()).sendHrEmailVerificationEmail(
                anyString(), any(), anyString(), any());
        assertThat(registrationRepository.count()).isZero();

        // First registration creates a pending row and dispatches verification.
        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        doNothing().when(emailService).sendRejection(anyString(), any());
        clearInvocations(emailService);

        // B5: duplicate pending email also gets uniform 201 with NO duplicate row and NO extra email.
        mockMvc.perform(registerRequest("  NEW.HR@Evalora.Local "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_EMAIL_VERIFICATION"))
                .andExpect(jsonPath("$.message").value(HrRegistrationService.REGISTER_MESSAGE));
        assertThat(registrationRepository.count()).isEqualTo(1);
        verify(emailService, never()).sendHrEmailVerificationEmail(
                anyString(), any(), anyString(), any());
    }

    @Test
    void verifyMovesRequestToPendingApprovalAndTokenIsSingleUse() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        String token = tokenFromUrl(captureVerificationUrl());

        mockMvc.perform(verifyRequest(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));

        HrRegistrationRequest verified = registrationRepository.findAll().getFirst();
        assertThat(verified.getStatus()).isEqualTo(HrRegistrationStatus.PENDING_APPROVAL);
        assertThat(verified.getEmailVerifiedAt()).isNotNull();
        assertThat(verified.getVerificationTokenHash()).isNull();
        assertThat(userRepository.existsByEmailIgnoreCase(APPLICANT_EMAIL)).isFalse();

        mockMvc.perform(verifyRequest(token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("This verification link is invalid or has expired."));
    }

    @Test
    void expiredTokenTransitionsToExpiredScrubsCredentialsAndAllowsReRegistration() throws Exception {
        mockMvc.perform(verifyRequest("unknown-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("This verification link is invalid or has expired."));

        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        String token = tokenFromUrl(captureVerificationUrl());
        HrRegistrationRequest pending = registrationRepository.findAll().getFirst();
        pending.setVerificationExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1));
        registrationRepository.saveAndFlush(pending);

        mockMvc.perform(verifyRequest(token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("This verification link is invalid or has expired."));

        HrRegistrationRequest expired = registrationRepository.findById(pending.getId()).orElseThrow();
        assertThat(expired.getStatus()).isEqualTo(HrRegistrationStatus.EXPIRED);
        assertThat(expired.getPasswordHash()).isNull();
        assertThat(expired.getVerificationTokenHash()).isNull();
        assertThat(expired.getVerificationExpiresAt()).isNull();

        // Legitimate user may register again after expiration.
        mockMvc.perform(registerRequest(APPLICANT_EMAIL))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_EMAIL_VERIFICATION"));
        assertThat(registrationRepository.count()).isEqualTo(2);
    }

    @Test
    void resendEnforcesCooldownIssuesNewTokenAndPreservesOldTokenOnDeliveryFailure() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        String firstToken = tokenFromUrl(captureVerificationUrl());
        doNothing().when(emailService).sendRejection(anyString(), any());
        clearInvocations(emailService);

        // First resend succeeds and rotates token.
        mockMvc.perform(post("/api/auth/hr-registration/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("workEmail", APPLICANT_EMAIL))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_EMAIL_VERIFICATION"));

        String secondToken = tokenFromUrl(captureVerificationUrl());
        assertThat(secondToken).isNotEqualTo(firstToken);

        // Immediate second resend hits cooldown (429 + Retry-After).
        mockMvc.perform(post("/api/auth/hr-registration/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("workEmail", APPLICANT_EMAIL))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        // Clear cooldown bucket to test provider failure preserves secondToken.
        rateLimitBucketRepository.deleteAll();
        doNothing().when(emailService).sendRejection(anyString(), any());
        clearInvocations(emailService);
        doThrow(new EmailDeliveryException("Provider down"))
                .when(emailService)
                .sendHrEmailVerificationEmail(anyString(), any(), anyString(), any());

        mockMvc.perform(post("/api/auth/hr-registration/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("workEmail", APPLICANT_EMAIL))))
                .andExpect(status().isOk());

        // Old firstToken is invalid, secondToken is STILL valid because failed send rolled back rotation!
        mockMvc.perform(verifyRequest(firstToken)).andExpect(status().isBadRequest());
        mockMvc.perform(verifyRequest(secondToken)).andExpect(status().isOk());

        // Unknown email still gets the same generic response and no email.
        doNothing().when(emailService).sendRejection(anyString(), any());
        clearInvocations(emailService);
        mockMvc.perform(post("/api/auth/hr-registration/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("workEmail", "nobody@evalora.local"))))
                .andExpect(status().isOk());
        verify(emailService, never()).sendHrEmailVerificationEmail(
                anyString(), any(), anyString(), any());
    }

    @Test
    void approvalRequiresAdminRoleAndVerifiedRequest() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        String token = tokenFromUrl(captureVerificationUrl());
        mockMvc.perform(verifyRequest(token)).andExpect(status().isOk());
        Long id = registrationRepository.findAll().getFirst().getId();

        User reviewer = new User();
        reviewer.setEmail("employee.reviewer@evalora.local");
        reviewer.setPasswordHash(new BCryptPasswordEncoder(12).encode(HR_PASSWORD));
        reviewer.setRole(Role.HR);
        reviewer.setEnabled(true);
        reviewer = userRepository.saveAndFlush(reviewer);

        // Public callers and non-admin roles cannot review requests or view outbox.
        mockMvc.perform(post("/api/admin/hr-registrations/" + id + "/approve"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/email-outbox"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/hr-registrations/" + id + "/approve")
                        .header(HttpHeaders.AUTHORIZATION,
                                "Bearer " + jwtService.generateToken(reviewer)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/email-outbox")
                        .header(HttpHeaders.AUTHORIZATION,
                                "Bearer " + jwtService.generateToken(reviewer)))
                .andExpect(status().isForbidden());
        assertThat(registrationRepository.findById(id).orElseThrow().getStatus())
                .isEqualTo(HrRegistrationStatus.PENDING_APPROVAL);

        // A request that has not verified its email cannot be approved.
        outboxRepository.deleteAll();
        registrationRepository.deleteAll();
        mockMvc.perform(registerRequest("second.hr@evalora.local")).andExpect(status().isCreated());
        Long unverifiedId = registrationRepository.findAll().getFirst().getId();
        mockMvc.perform(post("/api/admin/hr-registrations/" + unverifiedId + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("The applicant must verify their email address before approval."));
        assertThat(userRepository.existsByEmailIgnoreCase("second.hr@evalora.local")).isFalse();
    }

    @Test
    void hrApprovalCreatesHrAccountWith150CharOrganizationAndScrubsRequest() throws Exception {
        String longOrg = "O".repeat(150);
        mockMvc.perform(post("/api/auth/hr-registration/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "New HR",
                                "workEmail", APPLICANT_EMAIL,
                                "organizationName", longOrg,
                                "password", APPLICANT_PASSWORD,
                                "confirmPassword", APPLICANT_PASSWORD))))
                .andExpect(status().isCreated());

        String token = tokenFromUrl(captureVerificationUrl());
        mockMvc.perform(verifyRequest(token)).andExpect(status().isOk());
        Long id = registrationRepository.findAll().getFirst().getId();
        doNothing().when(emailService).sendRejection(anyString(), any());
        clearInvocations(emailService);

        mockMvc.perform(post("/api/admin/hr-registrations/" + id + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeCode\":\"HR-900\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty())
                // Outbox message is honestly PENDING in the HTTP response before afterCommit dispatch.
                .andExpect(jsonPath("$.emailDeliveryStatus").value("PENDING"));

        // After commit + synchronous test dispatch, the outbox row records provider handoff ACCEPTED.
        assertThat(outboxRepository.findFirstByRegistrationIdOrderByCreatedAtDesc(id))
                .isPresent()
                .get()
                .extracting(EmailOutboxMessage::getStatus)
                .isEqualTo(EmailOutboxStatus.ACCEPTED);

        HrRegistrationRequest approved = registrationRepository.findById(id).orElseThrow();
        assertThat(approved.getStatus()).isEqualTo(HrRegistrationStatus.APPROVED);
        assertThat(approved.getReviewedBy()).isEqualTo(adminUser.getId());
        assertThat(approved.getRejectionReason()).isNull();
        // B4: scrubbed after account creation.
        assertThat(approved.getPasswordHash()).isNull();
        assertThat(approved.getVerificationTokenHash()).isNull();

        User created = userRepository.findByEmailIgnoreCase(APPLICANT_EMAIL).orElseThrow();
        assertThat(created.getRole()).isEqualTo(Role.HR);
        assertThat(created.isEnabled()).isTrue();
        assertThat(passwordEncoder.matches(APPLICANT_PASSWORD, created.getPasswordHash())).isTrue();

        Employee employee = employeeRepository.findByUser_Id(created.getId()).orElseThrow();
        assertThat(employee.getEmployeeCode()).isEqualTo("HR-900");
        assertThat(employee.getFullName()).isEqualTo("New HR");
        assertThat(employee.getCompanyId()).isEqualTo(created.getCompanyId());
        assertThat(employee.getDepartment()).isEqualTo(longOrg);
        assertThat(employee.getDesignation()).isEqualTo("HR");
        assertThat(employee.getStatus().name()).isEqualTo("ACTIVE");

        ArgumentCaptor<String> loginUrl = ArgumentCaptor.forClass(String.class);
        verify(emailService, times(1)).sendHrRegistrationApprovedEmail(
                org.mockito.ArgumentMatchers.eq(APPLICANT_EMAIL),
                org.mockito.ArgumentMatchers.eq("New HR"), loginUrl.capture());
        assertThat(loginUrl.getValue()).isEqualTo("http://localhost:15173/login");

        // Approved requests cannot be approved or rejected again.
        mockMvc.perform(post("/api/admin/hr-registrations/" + id + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("This registration request has already been reviewed."));

        // The approved applicant can log in with the password chosen at registration.
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", APPLICANT_EMAIL, "password", APPLICANT_PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("HR"))
                .andReturn();
        assertThat(login.getResponse().getContentAsString()).contains("\"token\"");
    }

    @Test
    void hrCanListRejectScrubAndRejectedApplicantMayRegisterAgain() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        String token = tokenFromUrl(captureVerificationUrl());
        mockMvc.perform(verifyRequest(token)).andExpect(status().isOk());
        Long id = registrationRepository.findAll().getFirst().getId();

        mockMvc.perform(get("/api/admin/hr-registrations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].workEmail").value(APPLICANT_EMAIL))
                .andExpect(jsonPath("$[0].emailDeliveryStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$[0].verificationTokenHash").doesNotExist());

        mockMvc.perform(post("/api/admin/hr-registrations/" + id + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Not a verified employee\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Not a verified employee"));

        HrRegistrationRequest rejected = registrationRepository.findById(id).orElseThrow();
        verify(emailService).sendRejection(anyString(), any());
        assertThat(rejected.getPasswordHash()).isNull();
        assertThat(rejected.getVerificationTokenHash()).isNull();
        assertThat(userRepository.existsByEmailIgnoreCase(APPLICANT_EMAIL)).isFalse();

        mockMvc.perform(registerRequest(APPLICANT_EMAIL))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_EMAIL_VERIFICATION"));
    }

    @Test
    void hrCanInspectAndRetryFailedOutboxMessages() throws Exception {
        doThrow(new EmailDeliveryException("Temporary SMTP error"))
                .when(emailService)
                .sendHrEmailVerificationEmail(anyString(), any(), anyString(), any());

        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());

        EmailOutboxMessage pending = outboxRepository.findAll().getFirst();
        assertThat(pending.getStatus()).isEqualTo(EmailOutboxStatus.PENDING);
        assertThat(pending.getAttemptCount()).isEqualTo(1);
        assertThat(pending.getLastErrorCode()).isEqualTo("EMAIL_DELIVERY_FAILED");

        // ADMIN can list outbox messages.
        mockMvc.perform(get("/api/admin/email-outbox")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].lastErrorCode").value("EMAIL_DELIVERY_FAILED"));

        // Restore provider and trigger manual admin retry.
        doNothing().when(emailService)
                .sendHrEmailVerificationEmail(anyString(), any(), anyString(), any());

        mockMvc.perform(post("/api/admin/email-outbox/" + pending.getId() + "/retry")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        EmailOutboxMessage retried = outboxRepository.findById(pending.getId()).orElseThrow();
        assertThat(retried.getStatus()).isEqualTo(EmailOutboxStatus.ACCEPTED);
        assertThat(retried.getAcceptedAt()).isNotNull();
    }

    private MockHttpServletRequestBuilder registerRequest(String email) throws Exception {
        return post("/api/auth/hr-registration/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "fullName", "New HR",
                        "workEmail", email,
                        "organizationName", "Evalora",
                        "password", APPLICANT_PASSWORD,
                        "confirmPassword", APPLICANT_PASSWORD)));
    }

    private MockHttpServletRequestBuilder verifyRequest(String token) throws Exception {
        return post("/api/auth/hr-registration/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", token)));
    }

    private String captureVerificationUrl() {
        ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendHrEmailVerificationEmail(
                anyString(), any(), url.capture(), any());
        return url.getValue();
    }

    private static String tokenFromUrl(String url) {
        String query = URI.create(url).getQuery();
        assertThat(query).startsWith("token=");
        return query.substring("token=".length());
    }
}
