package com.evalora.backend.migration;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HrRegistrationHardeningMigrationTest {

    @Test
    void v9MigrationContainsAllHardeningChangesWithoutDestructiveTableDrops() {
        String sql = readMigration("V9__hr_registration_hardening.sql");

        assertThat(sql)
                .contains("ALTER COLUMN department TYPE VARCHAR(150)")
                .contains("'EXPIRED'")
                .contains("ALTER COLUMN password_hash DROP NOT NULL")
                .contains("CREATE TABLE rate_limit_buckets")
                .contains("uq_rate_limit_bucket_key")
                .contains("CREATE TABLE email_outbox_messages")
                .contains("'PENDING', 'ACCEPTED', 'FAILED', 'SKIPPED_DISABLED', 'CANCELLED'")
                .contains("ON DELETE SET NULL");

        String upper = sql.toUpperCase();
        assertThat(upper)
                .doesNotContain("DROP TABLE")
                .doesNotContain("TRUNCATE");
    }

    private static String readMigration(String fileName) {
        List<Path> candidates = List.of(
                Path.of("..", "database", "migrations", fileName),
                Path.of("database", "migrations", fileName));
        Path path = candidates.stream()
                .filter(Files::exists)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing migration: " + fileName));
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
