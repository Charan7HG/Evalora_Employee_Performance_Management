package com.evalora.backend.config;

import com.evalora.backend.entity.User;
import com.evalora.backend.entity.enums.Role;
import com.evalora.backend.repository.UserRepository;
import com.evalora.backend.util.*;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class AdminBootstrap {
    @Bean
    ApplicationRunner provisionAdministrator(UserRepository users, PasswordEncoder encoder,
            @Value("${EVALORA_ADMIN_EMAIL:}") String address,
            @Value("${EVALORA_ADMIN_PASSWORD:}") String password) {
        return args -> {
            if (address.isEmpty() && password.isEmpty()) return;
            String email = EmailNormalizer.normalize(address);
            if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || email.length() > 255
                    || password.length() < 12 || PasswordPolicy.violationMessage(password) != null)
                throw new IllegalStateException("Configure a valid EVALORA_ADMIN_EMAIL and strong EVALORA_ADMIN_PASSWORD (12+ characters)");
            var existing = users.findByEmailIgnoreCase(email);
            if (existing.isPresent() && existing.get().getRole() == Role.ADMIN) return;
            if (existing.isPresent() || users.existsByRole(Role.ADMIN))
                throw new IllegalStateException("Administrator bootstrap conflicts with an existing identity");
            var admin = new User();
            admin.setEmail(email);
            admin.setPasswordHash(encoder.encode(password));
            admin.setRole(Role.ADMIN);
            users.saveAndFlush(admin);
        };
    }
}
