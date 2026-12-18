package com.evalora.backend.config;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Fails startup safely when no explicit environment profile is configured or
 * when incompatible profiles are combined.
 *
 * <p>Valid environment profiles are {@code dev}, {@code prod}, {@code test},
 * {@code e2e-capture}, and {@code e2e-bootstrap}. Provider profiles such as
 * {@code gmail} may be combined with {@code dev} or {@code prod}, but never
 * replace an explicit environment profile.</p>
 */
@Component
public class EnvironmentProfileValidator {

    private static final Set<String> ENVIRONMENT_PROFILES = Set.of(
            "dev", "prod", "test", "e2e-capture", "e2e-bootstrap");

    public EnvironmentProfileValidator(Environment environment) {
        validate(environment.getActiveProfiles());
    }

    public static void validate(String... activeProfiles) {
        Set<String> active = Arrays.stream(activeProfiles == null ? new String[0] : activeProfiles)
                .filter(p -> p != null && !p.isBlank())
                .map(String::trim)
                .collect(Collectors.toSet());

        boolean isDev = active.contains("dev");
        boolean isProd = active.contains("prod");
        boolean isTest = active.contains("test");
        boolean isE2e = active.contains("e2e-capture") || active.contains("e2e-bootstrap");

        boolean hasEnvironmentProfile = active.stream().anyMatch(ENVIRONMENT_PROFILES::contains);
        if (!hasEnvironmentProfile) {
            throw new IllegalStateException(
                    "SPRING_PROFILES_ACTIVE must explicitly specify an environment profile "
                            + "(dev, prod, test, e2e-capture, or e2e-bootstrap). Refusing to start "
                            + "with an implicit or empty profile.");
        }

        if (isDev && isProd) {
            throw new IllegalStateException(
                    "Incompatible profiles active: 'dev' and 'prod' must never be combined.");
        }

        if (isProd && isE2e) {
            throw new IllegalStateException(
                    "Incompatible profiles active: 'prod' must never be combined with E2E profiles.");
        }

        if (isDev && isE2e) {
            throw new IllegalStateException(
                    "Incompatible profiles active: 'dev' must never be combined with E2E profiles.");
        }

        if (isTest && (isProd || isDev)) {
            throw new IllegalStateException(
                    "Incompatible profiles active: 'test' must not be combined with 'dev' or 'prod'.");
        }
    }
}
