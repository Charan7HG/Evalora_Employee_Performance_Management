package com.evalora.backend.service;

import com.evalora.backend.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

/**
 * Abuse protection for public HR registration and verification resend endpoints.
 *
 * <p>Limits are enforced persistently by both client IP and normalized email
 * across hourly and daily windows, plus a resend cooldown per email.
 * Email addresses are hashed in bucket keys so raw addresses are not proliferated
 * in operational rate-limit records.</p>
 */
@Service
public class RegistrationAbuseGuard {

    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);

    private static final String REGISTER_LIMIT_MESSAGE =
            "Too many registration attempts. Please try again later.";
    private static final String RESEND_COOLDOWN_MESSAGE =
            "Please wait before requesting another verification email.";
    private static final String RESEND_LIMIT_MESSAGE =
            "Too many verification email requests. Please try again later.";

    private final RateLimitStore rateLimitStore;
    private final int registerIpPerHour;
    private final int registerIpPerDay;
    private final int registerEmailPerHour;
    private final int registerEmailPerDay;
    private final int resendCooldownSeconds;
    private final int resendIpPerHour;
    private final int resendIpPerDay;
    private final int resendEmailPerHour;
    private final int resendEmailPerDay;

    public RegistrationAbuseGuard(
            RateLimitStore rateLimitStore,
            @Value("${evalora.hr-registration.rate-limit.register-ip-per-hour:10}") int registerIpPerHour,
            @Value("${evalora.hr-registration.rate-limit.register-ip-per-day:30}") int registerIpPerDay,
            @Value("${evalora.hr-registration.rate-limit.register-email-per-hour:3}") int registerEmailPerHour,
            @Value("${evalora.hr-registration.rate-limit.register-email-per-day:5}") int registerEmailPerDay,
            @Value("${evalora.hr-registration.rate-limit.resend-cooldown-seconds:60}") int resendCooldownSeconds,
            @Value("${evalora.hr-registration.rate-limit.resend-ip-per-hour:15}") int resendIpPerHour,
            @Value("${evalora.hr-registration.rate-limit.resend-ip-per-day:50}") int resendIpPerDay,
            @Value("${evalora.hr-registration.rate-limit.resend-email-per-hour:5}") int resendEmailPerHour,
            @Value("${evalora.hr-registration.rate-limit.resend-email-per-day:10}") int resendEmailPerDay) {
        this.rateLimitStore = rateLimitStore;
        this.registerIpPerHour = registerIpPerHour;
        this.registerIpPerDay = registerIpPerDay;
        this.registerEmailPerHour = registerEmailPerHour;
        this.registerEmailPerDay = registerEmailPerDay;
        this.resendCooldownSeconds = resendCooldownSeconds;
        this.resendIpPerHour = resendIpPerHour;
        this.resendIpPerDay = resendIpPerDay;
        this.resendEmailPerHour = resendEmailPerHour;
        this.resendEmailPerDay = resendEmailPerDay;
    }

    public void checkRegisterAllowed(String clientIp, String normalizedEmail) {
        String ipKey = sanitizeIp(clientIp);
        String emailKey = hashKey(normalizedEmail);

        enforce("register:ip:" + ipKey + ":hour", registerIpPerHour, HOUR, REGISTER_LIMIT_MESSAGE);
        enforce("register:ip:" + ipKey + ":day", registerIpPerDay, DAY, REGISTER_LIMIT_MESSAGE);
        enforce("register:email:" + emailKey + ":hour", registerEmailPerHour, HOUR, REGISTER_LIMIT_MESSAGE);
        enforce("register:email:" + emailKey + ":day", registerEmailPerDay, DAY, REGISTER_LIMIT_MESSAGE);
    }

    public void checkResendAllowed(String clientIp, String normalizedEmail) {
        String ipKey = sanitizeIp(clientIp);
        String emailKey = hashKey(normalizedEmail);

        enforce("resend:ip:" + ipKey + ":hour", resendIpPerHour, HOUR, RESEND_LIMIT_MESSAGE);
        enforce("resend:ip:" + ipKey + ":day", resendIpPerDay, DAY, RESEND_LIMIT_MESSAGE);
        enforce("resend:email:" + emailKey + ":hour", resendEmailPerHour, HOUR, RESEND_LIMIT_MESSAGE);
        enforce("resend:email:" + emailKey + ":day", resendEmailPerDay, DAY, RESEND_LIMIT_MESSAGE);
        if (resendCooldownSeconds > 0) {
            enforce("resend:email:" + emailKey + ":cooldown", 1,
                    Duration.ofSeconds(resendCooldownSeconds), RESEND_COOLDOWN_MESSAGE);
        }
    }

    private void enforce(String bucketKey, int limit, Duration window, String message) {
        RateLimitStore.RateLimitDecision decision = rateLimitStore.consume(bucketKey, limit, window);
        if (!decision.allowed()) {
            throw new RateLimitExceededException(message, decision.retryAfterSeconds());
        }
    }

    private static String sanitizeIp(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return "unknown";
        }
        String trimmed = clientIp.trim();
        return trimmed.length() > 100 ? trimmed.substring(0, 100) : trimmed;
    }

    private static String hashKey(String value) {
        String safe = value == null ? "" : value;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(safe.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
