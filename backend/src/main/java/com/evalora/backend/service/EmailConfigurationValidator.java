package com.evalora.backend.service;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Validates outbound email provider configuration at startup whenever email
 * delivery is enabled outside automated test/E2E capture profiles.
 *
 * <p>Prevents a deployed backend from accepting requests when SMTP or Brevo
 * credentials are missing. Never logs secrets or credentials.</p>
 */
@Component
public class EmailConfigurationValidator {

    public EmailConfigurationValidator(Environment environment) {
        validate(environment);
    }

    public static void validate(Environment environment) {
        if (environment.acceptsProfiles(Profiles.of("test | e2e-capture | e2e-bootstrap"))) {
            return;
        }
        EmailSettings settings = EmailSettings.from(environment);
        if (!settings.enabled()) {
            return;
        }

        boolean isProd = environment.acceptsProfiles(Profiles.of("prod"));
        String fromAddress = settings.fromAddress();
        if (fromAddress == null || fromAddress.isBlank()) {
            throw new IllegalStateException(
                    "EVALORA_MAIL_FROM_ADDRESS must be set when email delivery is enabled.");
        }
        if (isProd && fromAddress.toLowerCase().endsWith(".local")) {
            throw new IllegalStateException(
                    "Production email delivery requires a verified sender domain; "
                            + "EVALORA_MAIL_FROM_ADDRESS must not use a .local address.");
        }

        if (environment.acceptsProfiles(Profiles.of("gmail | smtp"))) {
            requireProperty(environment, "spring.mail.host", "SMTP_HOST");
            requireProperty(environment, "spring.mail.username", "SMTP_USERNAME");
            requireProperty(environment, "spring.mail.password", "SMTP_PASSWORD");
        } else {
            String apiKey = firstNonBlank(
                    environment.getProperty("BREVO_API_KEY"),
                    environment.getProperty("evalora.brevo.api-key"));
            if (apiKey == null) {
                throw new IllegalStateException(
                        "BREVO_API_KEY must be set when email delivery is enabled without the gmail profile.");
            }
        }
    }

    private static void requireProperty(Environment environment, String property, String envHint) {
        String value = environment.getProperty(property);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    envHint + " (" + property + ") must be set when gmail email delivery is enabled.");
        }
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}
