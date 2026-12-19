package com.evalora.backend.migration;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JobCategoryKpiAssignmentMigrationTest {

    @Test
    void v12LeavesExistingEmployeeCategoriesUnsetUntilHrClassifiesThem() {
        String sql = readMigration("V12__employee_job_category.sql");

        assertThat(sql)
                .contains("ALTER TABLE employees")
                .contains("ADD COLUMN job_category VARCHAR(40)")
                .contains("ck_employees_job_category")
                .contains("'SOFTWARE_DEVELOPER'")
                .contains("'QA_TESTER'")
                .contains("'DEVOPS_ENGINEER'")
                .contains("'DATA_ANALYST'")
                .contains("'UI_UX_DESIGNER'")
                .doesNotContain("NOT NULL")
                .doesNotContain("DEFAULT");
        assertThat(sql.toUpperCase())
                .doesNotContain("UPDATE EMPLOYEES")
                .doesNotContain("DROP TABLE")
                .doesNotContain("TRUNCATE");
    }

    @Test
    void v11AddsSafeCategoryDefaultsAndChecksWithoutChangingExistingMigrations() {
        String sql = readMigration("V11__job_category_kpi_assignment.sql");

        assertThat(sql)
                .contains("ALTER TABLE kpi_master")
                .contains("ALTER TABLE employee_assignments")
                .contains("DEFAULT 'OTHER'")
                .contains("ck_kpi_master_job_category")
                .contains("ck_employee_assignment_job_category")
                .contains("'SOFTWARE_DEVELOPER'")
                .contains("'QA_TESTER'")
                .contains("'DEVOPS_ENGINEER'")
                .contains("'DATA_ANALYST'")
                .contains("'UI_UX_DESIGNER'");
        assertThat(sql.toUpperCase())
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
