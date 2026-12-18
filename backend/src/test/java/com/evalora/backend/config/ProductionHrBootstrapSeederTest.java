package com.evalora.backend.config;

import com.evalora.backend.entity.Employee;
import com.evalora.backend.entity.User;
import com.evalora.backend.entity.enums.Role;
import com.evalora.backend.repository.EmployeeRepository;
import com.evalora.backend.repository.UserRepository;
import com.evalora.backend.util.PasswordPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductionHrBootstrapSeederTest {

    private static final String EMAIL = "hr.prod@example.com";
    private static final String PASSWORD = "ProdHr@2026!";

    private UserRepository userRepository;
    private EmployeeRepository employeeRepository;
    private PasswordEncoder passwordEncoder;
    private MockEnvironment environment;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        employeeRepository = mock(EmployeeRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        environment = new MockEnvironment();
    }

    @Test
    void doesNothingWhenNoHrExistsAndConfigIsMissing() {
        when(userRepository.existsByRole(Role.HR)).thenReturn(false);

        assertThatCode(() -> seeder().run(null)).doesNotThrowAnyException();
        verify(userRepository, never()).saveAndFlush(any());
        verify(employeeRepository, never()).saveAndFlush(any());
    }

    @Test
    void failsWhenNoHrExistsAndConfigIsPartial() {
        when(userRepository.existsByRole(Role.HR)).thenReturn(false);
        environment.setProperty("evalora.production.hr.email", EMAIL);

        assertThatThrownBy(() -> seeder().run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("both email and password");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void skipsSafelyWhenHrAlreadyExistsEvenWithLeftoverPartialConfig() {
        when(userRepository.existsByRole(Role.HR)).thenReturn(true);
        environment.setProperty("evalora.production.hr.email", EMAIL);

        assertThatCode(() -> seeder().run(null)).doesNotThrowAnyException();
        verify(userRepository, never()).saveAndFlush(any());
        verify(employeeRepository, never()).saveAndFlush(any());
    }

    @Test
    void skipsSafelyWhenHrAlreadyExistsEvenWithInvalidPasswordLeftover() {
        when(userRepository.existsByRole(Role.HR)).thenReturn(true);
        environment.setProperty("evalora.production.hr.email", EMAIL);
        environment.setProperty("evalora.production.hr.password", "weak");

        assertThatCode(() -> seeder().run(null)).doesNotThrowAnyException();
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsOverlongPasswordWhenCreatingInitialHr() {
        when(userRepository.existsByRole(Role.HR)).thenReturn(false);
        environment.setProperty("evalora.production.hr.email", EMAIL);
        environment.setProperty("evalora.production.hr.password", "a".repeat(75) + "1!");

        assertThatThrownBy(() -> seeder().run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(PasswordPolicy.MAX_LENGTH_MESSAGE);
    }

    @Test
    void createsInitialHrWhenConfigIsCompleteAndNoHrExists() {
        when(userRepository.existsByRole(Role.HR)).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase(EMAIL)).thenReturn(false);
        when(employeeRepository.existsByEmployeeCodeIgnoreCase("HR-001")).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("bcrypt-hash");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(employeeRepository.saveAndFlush(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));

        environment.setProperty("evalora.production.hr.email", EMAIL);
        environment.setProperty("evalora.production.hr.password", PASSWORD);

        seeder().run(null);

        verify(userRepository).saveAndFlush(any(User.class));
        verify(employeeRepository).saveAndFlush(any(Employee.class));
    }

    private ProductionHrBootstrapSeeder seeder() {
        return new ProductionHrBootstrapSeeder(
                userRepository, employeeRepository, passwordEncoder, environment);
    }
}
