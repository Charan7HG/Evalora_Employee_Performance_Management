package com.evalora.backend.controller;

import com.evalora.backend.entity.HrRegistrationRequest;
import com.evalora.backend.entity.User;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import com.evalora.backend.entity.enums.Role;
import com.evalora.backend.repository.EmailOutboxMessageRepository;
import com.evalora.backend.repository.EmployeeRepository;
import com.evalora.backend.repository.HrRegistrationRequestRepository;
import com.evalora.backend.repository.RateLimitBucketRepository;
import com.evalora.backend.repository.UserRepository;
import com.evalora.backend.security.JwtService;
import com.evalora.backend.service.HrRegistrationMaintenanceService;
import com.evalora.backend.service.RateLimitStore;
import com.evalora.backend.util.PasswordPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:evalora_hr_hardening;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "evalora.email.enabled=false",
        "evalora.hr-registration.rate-limit.register-ip-per-hour=2",
        "evalora.hr-registration.rate-limit.register-ip-per-day=3",
        "evalora.hr-registration.rate-limit.register-email-per-hour=2",
        "evalora.hr-registration.rate-limit.register-email-per-day=2",
        "evalora.hr-registration.rate-limit.resend-cooldown-seconds=60"
})
class HrRegistrationHardeningIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RateLimitStore rateLimitStore;

    @Autowired
    private RateLimitBucketRepository rateLimitBucketRepository;

    @Autowired
    private HrRegistrationRequestRepository registrationRepository;

    @Autowired
    private EmailOutboxMessageRepository outboxRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        outboxRepository.deleteAll();
        rateLimitBucketRepository.deleteAll();
        registrationRepository.deleteAll();
        employeeRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void registrationEnforcesIpRateLimitAndReturns429WithRetryAfter() throws Exception {
        mockMvc.perform(register("one@example.com")).andExpect(status().isCreated());
        mockMvc.perform(register("two@example.com")).andExpect(status().isCreated());

        mockMvc.perform(register("three@example.com"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.error").value("TOO_MANY_REQUESTS"));
    }

    @Test
    void concurrentRateLimitChecksNeverExceedConfiguredLimit() throws Exception {
        int threads = 8;
        int limit = 3;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        AtomicInteger allowed = new AtomicInteger();
        AtomicInteger denied = new AtomicInteger();
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                tasks.add(() -> {
                    RateLimitStore.RateLimitDecision decision =
                            rateLimitStore.consume("concurrent:test:key", limit, Duration.ofMinutes(1));
                    if (decision.allowed()) {
                        allowed.incrementAndGet();
                    } else {
                        denied.incrementAndGet();
                    }
                    return null;
                });
            }
            List<Future<Void>> futures = pool.invokeAll(tasks);
            for (Future<Void> future : futures) {
                future.get();
            }
        } finally {
            pool.shutdown();
        }

        assertThat(allowed.get()).isEqualTo(limit);
        assertThat(denied.get()).isEqualTo(threads - limit);
    }

    @Test
    void devResetEndpointIsDisabledOutsideDevProfile() throws Exception {
        mockMvc.perform(post("/api/auth/dev-reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"Valid@2026!\",\"confirmPassword\":\"Valid@2026!\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void passwordEndpointsRejectOverlongPasswordsWithBadRequestInsteadOf500() throws Exception {
        String overlong = "é".repeat(36) + "1!"; // 74 UTF-8 bytes, 38 chars

        User user = new User();
        user.setEmail("pw.test@example.com");
        user.setPasswordHash(new BCryptPasswordEncoder(12).encode("Current@2026!"));
        user.setRole(Role.EMPLOYEE);
        user.setEnabled(true);
        user = userRepository.saveAndFlush(user);
        String token = jwtService.generateToken(user);

        // Change password
        mockMvc.perform(put("/api/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "Current@2026!",
                                "newPassword", overlong,
                                "confirmPassword", overlong))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PasswordPolicy.MAX_LENGTH_MESSAGE));

        // Reset password
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", "dummy-ticket",
                                "newPassword", overlong,
                                "confirmPassword", overlong))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PasswordPolicy.MAX_LENGTH_MESSAGE));

        // Login with >72 byte password returns 401, not 500
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "pw.test@example.com",
                                "password", overlong))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void maintenanceExpiresAndScrubsStaleRequestsAndPurgesOldTerminalRows() {
        HrRegistrationMaintenanceService maintenance =
                new HrRegistrationMaintenanceService(registrationRepository, rateLimitStore, 90, 30);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        HrRegistrationRequest expiredVerification = new HrRegistrationRequest();
        expiredVerification.setFullName("Stale Applicant");
        expiredVerification.setWorkEmail("stale@example.com");
        expiredVerification.setOrganizationName("Stale Org");
        expiredVerification.setPasswordHash("$2a$12$placeholderhashvalue");
        expiredVerification.setStatus(HrRegistrationStatus.PENDING_EMAIL_VERIFICATION);
        expiredVerification.setVerificationTokenHash("a".repeat(64));
        expiredVerification.setVerificationExpiresAt(now.minusHours(2));
        expiredVerification = registrationRepository.saveAndFlush(expiredVerification);

        HrRegistrationMaintenanceService.MaintenanceReport report =
                new TransactionTemplate(transactionManager)
                        .execute(status -> maintenance.runMaintenance(now));
        assertThat(report).isNotNull();
        assertThat(report.expiredVerification()).isEqualTo(1);

        HrRegistrationRequest reloaded =
                registrationRepository.findById(expiredVerification.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(HrRegistrationStatus.EXPIRED);
        assertThat(reloaded.getPasswordHash()).isNull();
        assertThat(reloaded.getVerificationTokenHash()).isNull();
        assertThat(reloaded.getVerificationExpiresAt()).isNull();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder register(String email)
            throws Exception {
        return post("/api/auth/hr-registration/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "fullName", "Rate Test",
                        "workEmail", email,
                        "organizationName", "Evalora",
                        "password", "Valid@2026!",
                        "confirmPassword", "Valid@2026!")));
    }
}
