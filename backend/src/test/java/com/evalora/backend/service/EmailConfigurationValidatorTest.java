package com.evalora.backend.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailConfigurationValidatorTest {

    @Test
    void skipsValidationInTestAndE2eProfiles() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("test");
        env.setProperty("EVALORA_EMAIL_ENABLED", "true");

        assertThatCode(() -> EmailConfigurationValidator.validate(env))
                .doesNotThrowAnyException();

        env.setActiveProfiles("e2e-capture");
        assertThatCode(() -> EmailConfigurationValidator.validate(env))
                .doesNotThrowAnyException();
    }

    @Test
    void skipsValidationWhenEmailIsDisabled() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        env.setProperty("EVALORA_EMAIL_ENABLED", "false");

        assertThatCode(() -> EmailConfigurationValidator.validate(env))
                .doesNotThrowAnyException();
    }

    @Test
    void requiresBrevoKeyWhenEnabledInProdWithoutGmail() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        env.setProperty("EVALORA_EMAIL_ENABLED", "true");
        env.setProperty("EVALORA_MAIL_FROM_ADDRESS", "no-reply@example.com");

        assertThatThrownBy(() -> EmailConfigurationValidator.validate(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BREVO_API_KEY");

        env.setProperty("BREVO_API_KEY", "test-key");
        assertThatCode(() -> EmailConfigurationValidator.validate(env))
                .doesNotThrowAnyException();
    }

    @Test
    void requiresSmtpCredentialsWhenEnabledWithGmailProfile() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod", "gmail");
        env.setProperty("EVALORA_EMAIL_ENABLED", "true");
        env.setProperty("EVALORA_MAIL_FROM_ADDRESS", "no-reply@example.com");
        env.setProperty("spring.mail.host", "smtp.gmail.com");

        assertThatThrownBy(() -> EmailConfigurationValidator.validate(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SMTP_USERNAME");

        env.setProperty("spring.mail.username", "sender@example.com");
        env.setProperty("spring.mail.password", "app-password");
        assertThatCode(() -> EmailConfigurationValidator.validate(env))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsDotLocalSenderInProductionWhenEnabled() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        env.setProperty("EVALORA_EMAIL_ENABLED", "true");
        env.setProperty("EVALORA_MAIL_FROM_ADDRESS", "evalora@evalora.local");
        env.setProperty("BREVO_API_KEY", "test-key");

        assertThatThrownBy(() -> EmailConfigurationValidator.validate(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(".local");
    }
}
