package com.evalora.backend.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EnvironmentProfileValidatorTest {

    @Test
    void rejectsMissingOrEmptyProfiles() {
        assertThatThrownBy(EnvironmentProfileValidator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SPRING_PROFILES_ACTIVE");

        assertThatThrownBy(() -> EnvironmentProfileValidator.validate("   "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SPRING_PROFILES_ACTIVE");

        assertThatThrownBy(() -> EnvironmentProfileValidator.validate("gmail"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SPRING_PROFILES_ACTIVE");
    }

    @Test
    void rejectsConflictingProfiles() {
        assertThatThrownBy(() -> EnvironmentProfileValidator.validate("dev", "prod"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dev")
                .hasMessageContaining("prod");

        assertThatThrownBy(() -> EnvironmentProfileValidator.validate("prod", "e2e-capture"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("prod");

        assertThatThrownBy(() -> EnvironmentProfileValidator.validate("dev", "e2e-bootstrap"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dev");

        assertThatThrownBy(() -> EnvironmentProfileValidator.validate("test", "prod"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test");
    }

    @ParameterizedTest
    @ValueSource(strings = { "dev", "prod", "test", "e2e-capture", "e2e-bootstrap" })
    void acceptsExplicitEnvironmentProfiles(String profile) {
        assertThatCode(() -> EnvironmentProfileValidator.validate(profile))
                .doesNotThrowAnyException();
    }

    @Test
    void acceptsValidCombinationsWithProviderAndE2eProfiles() {
        assertThatCode(() -> EnvironmentProfileValidator.validate("prod", "gmail"))
                .doesNotThrowAnyException();
        assertThatCode(() -> EnvironmentProfileValidator.validate("dev", "gmail"))
                .doesNotThrowAnyException();
        assertThatCode(() -> EnvironmentProfileValidator.validate("e2e-capture", "e2e-bootstrap"))
                .doesNotThrowAnyException();
    }
}
