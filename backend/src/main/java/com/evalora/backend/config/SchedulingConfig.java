package com.evalora.backend.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables background schedulers (email outbox retry and HR registration
 * expiration/retention maintenance). Disabled in test configurations so
 * tests remain deterministic.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
        name = "evalora.scheduling.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class SchedulingConfig {
}
