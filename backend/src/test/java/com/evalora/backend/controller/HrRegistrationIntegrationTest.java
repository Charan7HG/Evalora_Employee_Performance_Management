package com.evalora.backend.controller;

import com.evalora.backend.entity.Employee;
import com.evalora.backend.entity.HrRegistrationRequest;
import com.evalora.backend.entity.User;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import com.evalora.backend.entity.enums.Role;
import com.evalora.backend.repository.EmployeeRepository;
import com.evalora.backend.repository.HrRegistrationRequestRepository;
import com.evalora.backend.repository.UserRepository;
import com.evalora.backend.security.JwtService;
import com.evalora.backend.service.EmailService;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:evalora_hr_registration;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "EVALORA_EMAIL_ENABLED=true"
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

    private User hrUser;
    private String hrToken;

    @BeforeEach
    void setUp() {
        registrationRepository.deleteAll();
        employeeRepository.deleteAll();
        userRepository.deleteAll();
        doNothing().when(emailService).sendHrEmailVerificationEmail(
                anyString(), any(), anyString(), any());
        doNothing().when(emailService).sendHrRegistrationApprovedEmail(
                anyString(), any(), anyString());
        clearInvocations(emailService);

        hrUser = new User();
        hrUser.setEmail(HR_EMAIL);
        hrUser.setPasswordHash(new BCryptPasswordEncoder(12).encode(HR_PASSWORD));
        hrUser.setRole(Role.HR);
        hrUser.setEnabled(true);
        hrUser = userRepository.saveAndFlush(hrUser);

        Employee profile = new Employee();
        profile.setUser(hrUser);
        profile.setEmployeeCode("HR-000");
        profile.setFullName("Admin HR");
        profile.setDesignation("HR");
        employeeRepository.saveAndFlush(profile);

        hrToken = jwtService.generateToken(hrUser);
    }

    @Test
    void registerStoresHashedPasswordAndTokenWithoutCreatingAnAccount() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_EMAIL_VERIFICATION"));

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

        // No account and no HR privilege exists until explicit approval.
        assertThat(userRepository.existsByEmailIgnoreCase(APPLICANT_EMAIL)).isFalse();
        assertThat(userRepository.existsByRole(Role.HR)).isTrue();
        assertThat(userRepository.findAll()).hasSize(1);

        String url = captureVerificationUrl();
        assertThat(url).startsWith("http://localhost:15173/hr/register/verify?token=");
        assertThat(url).doesNotContain(saved.getVerificationTokenHash());
    }

    @Test
    void registerValidatesPasswordConfirmationPolicyAndDuplicates() throws Exception {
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

        mockMvc.perform(registerRequest(HR_EMAIL))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("An account with this email already exists."));

        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        mockMvc.perform(registerRequest("  NEW.HR@Evalora.Local "))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("A registration request for this email is already pending review."));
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
    void expiredOrUnknownTokensAreRejectedGenerically() throws Exception {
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
        assertThat(registrationRepository.findAll().getFirst().getStatus())
                .isEqualTo(HrRegistrationStatus.PENDING_EMAIL_VERIFICATION);
    }

    @Test
    void resendIssuesANewTokenAndInvalidatesThePreviousOne() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        String firstToken = tokenFromUrl(captureVerificationUrl());
        clearInvocations(emailService);

        mockMvc.perform(post("/api/auth/hr-registration/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("workEmail", APPLICANT_EMAIL))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_EMAIL_VERIFICATION"));

        String secondToken = tokenFromUrl(captureVerificationUrl());
        assertThat(secondToken).isNotEqualTo(firstToken);

        mockMvc.perform(verifyRequest(firstToken)).andExpect(status().isBadRequest());
        mockMvc.perform(verifyRequest(secondToken)).andExpect(status().isOk());

        // Unknown email still gets the same generic response and no email.
        clearInvocations(emailService);
        mockMvc.perform(post("/api/auth/hr-registration/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("workEmail", "nobody@evalora.local"))))
                .andExpect(status().isOk());
        verify(emailService, never()).sendHrEmailVerificationEmail(
                anyString(), any(), anyString(), any());
    }

    @Test
    void approvalRequiresHrRoleAndVerifiedRequest() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        String token = tokenFromUrl(captureVerificationUrl());
        mockMvc.perform(verifyRequest(token)).andExpect(status().isOk());
        Long id = registrationRepository.findAll().getFirst().getId();

        User employeeUser = new User();
        employeeUser.setEmail("employee.reviewer@evalora.local");
        employeeUser.setPasswordHash(new BCryptPasswordEncoder(12).encode(HR_PASSWORD));
        employeeUser.setRole(Role.EMPLOYEE);
        employeeUser.setEnabled(true);
        employeeUser = userRepository.saveAndFlush(employeeUser);

        // Public callers and non-HR roles cannot review requests.
        mockMvc.perform(post("/api/hr/hr-registrations/" + id + "/approve"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/hr/hr-registrations/" + id + "/approve")
                        .header(HttpHeaders.AUTHORIZATION,
                                "Bearer " + jwtService.generateToken(employeeUser)))
                .andExpect(status().isForbidden());
        assertThat(registrationRepository.findById(id).orElseThrow().getStatus())
                .isEqualTo(HrRegistrationStatus.PENDING_APPROVAL);

        // A request that has not verified its email cannot be approved.
        registrationRepository.deleteAll();
        mockMvc.perform(registerRequest("second.hr@evalora.local")).andExpect(status().isCreated());
        Long unverifiedId = registrationRepository.findAll().getFirst().getId();
        mockMvc.perform(post("/api/hr/hr-registrations/" + unverifiedId + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + hrToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("The applicant must verify their email address before approval."));
        assertThat(userRepository.existsByEmailIgnoreCase("second.hr@evalora.local")).isFalse();
    }

    @Test
    void hrApprovalCreatesAnEnabledHrAccountAndProfileAndSendsApprovalEmail() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        String token = tokenFromUrl(captureVerificationUrl());
        mockMvc.perform(verifyRequest(token)).andExpect(status().isOk());
        Long id = registrationRepository.findAll().getFirst().getId();
        clearInvocations(emailService);

        mockMvc.perform(post("/api/hr/hr-registrations/" + id + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeCode\":\"HR-900\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty());

        HrRegistrationRequest approved = registrationRepository.findById(id).orElseThrow();
        assertThat(approved.getStatus()).isEqualTo(HrRegistrationStatus.APPROVED);
        assertThat(approved.getReviewedBy()).isEqualTo(hrUser.getId());
        assertThat(approved.getRejectionReason()).isNull();

        User created = userRepository.findByEmailIgnoreCase(APPLICANT_EMAIL).orElseThrow();
        assertThat(created.getRole()).isEqualTo(Role.HR);
        assertThat(created.isEnabled()).isTrue();
        assertThat(passwordEncoder.matches(APPLICANT_PASSWORD, created.getPasswordHash())).isTrue();

        Employee employee = employeeRepository.findByUser_Id(created.getId()).orElseThrow();
        assertThat(employee.getEmployeeCode()).isEqualTo("HR-900");
        assertThat(employee.getFullName()).isEqualTo("New HR");
        assertThat(employee.getDesignation()).isEqualTo("HR");
        assertThat(employee.getStatus().name()).isEqualTo("ACTIVE");

        ArgumentCaptor<String> loginUrl = ArgumentCaptor.forClass(String.class);
        verify(emailService, times(1)).sendHrRegistrationApprovedEmail(
                org.mockito.ArgumentMatchers.eq(APPLICANT_EMAIL),
                org.mockito.ArgumentMatchers.eq("New HR"), loginUrl.capture());
        assertThat(loginUrl.getValue()).isEqualTo("http://localhost:15173/login");

        // Approved requests cannot be approved or rejected again.
        mockMvc.perform(post("/api/hr/hr-registrations/" + id + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + hrToken))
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
    void hrCanListRejectAndRejectedApplicantMayRegisterAgain() throws Exception {
        mockMvc.perform(registerRequest(APPLICANT_EMAIL)).andExpect(status().isCreated());
        String token = tokenFromUrl(captureVerificationUrl());
        mockMvc.perform(verifyRequest(token)).andExpect(status().isOk());
        Long id = registrationRepository.findAll().getFirst().getId();

        mockMvc.perform(get("/api/hr/hr-registrations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + hrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].workEmail").value(APPLICANT_EMAIL))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$[0].verificationTokenHash").doesNotExist());

        mockMvc.perform(post("/api/hr/hr-registrations/" + id + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Not a verified employee\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Not a verified employee"));

        assertThat(userRepository.existsByEmailIgnoreCase(APPLICANT_EMAIL)).isFalse();

        mockMvc.perform(registerRequest(APPLICANT_EMAIL))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_EMAIL_VERIFICATION"));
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
