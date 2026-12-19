package com.evalora.backend.config;

import com.evalora.backend.entity.User;
import com.evalora.backend.entity.enums.Role;
import com.evalora.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminBootstrapTest {

    private static final String EMAIL = "admin@example.test";
    private static final String PASSWORD = "Bootstrap-Password-2026!";

    private UserRepository users;
    private PasswordEncoder encoder;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        encoder = new BCryptPasswordEncoder();
    }

    @Test
    void createsGlobalAdminWithBcryptHash() throws Exception {
        when(users.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.empty());
        when(users.existsByRole(Role.ADMIN)).thenReturn(false);
        when(users.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        runner(EMAIL, PASSWORD).run(null);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo(EMAIL);
        assertThat(saved.getRole()).isEqualTo(Role.ADMIN);
        assertThat(saved.getCompanyId()).isNull();
        assertThat(saved.getPasswordHash()).startsWith("$2");
        assertThat(encoder.matches(PASSWORD, saved.getPasswordHash())).isTrue();
    }

    @Test
    void preservesAnExistingGlobalAdminsPasswordOnRestart() throws Exception {
        User existing = new User();
        existing.setEmail(EMAIL);
        existing.setRole(Role.ADMIN);
        existing.setPasswordHash("existing-hash");
        when(users.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(existing));

        runner(EMAIL, "Different-Password-2026!").run(null);

        assertThat(existing.getPasswordHash()).isEqualTo("existing-hash");
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void rejectsIncompleteOrWeakBootstrapConfiguration() {
        assertThatThrownBy(() -> runner(EMAIL, "").run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("EVALORA_ADMIN_EMAIL");
        assertThatThrownBy(() -> runner(EMAIL, "weak").run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("EVALORA_ADMIN_EMAIL");
        verifyNoInteractions(users);
    }

    @Test
    void rejectsAnExistingNonAdminIdentityOrAnotherGlobalAdmin() {
        User hr = new User();
        hr.setRole(Role.HR);
        when(users.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(hr));
        assertThatThrownBy(() -> runner(EMAIL, PASSWORD).run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("conflicts");

        when(users.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.empty());
        when(users.existsByRole(Role.ADMIN)).thenReturn(true);
        assertThatThrownBy(() -> runner(EMAIL, PASSWORD).run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("conflicts");
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void doesNothingWhenBootstrapIsNotConfigured() throws Exception {
        runner("", "").run(null);

        verifyNoInteractions(users);
    }

    private ApplicationRunner runner(String email, String password) {
        return new AdminBootstrap().provisionAdministrator(users, encoder, email, password);
    }
}
