package com.evalora.backend.controller;

import com.evalora.backend.entity.enums.Role;
import com.evalora.backend.repository.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;

@RestController
@RequestMapping("/api/admin/accounts")
public class AdminAccountsController {
    private final UserRepository users;
    private final CompanyRepository companies;

    public AdminAccountsController(UserRepository users, CompanyRepository companies) {
        this.users = users;
        this.companies = companies;
    }

    public record Account(Long id, String email, Long companyId, String company, boolean enabled) {}

    @GetMapping
    @Transactional(readOnly=true)
    public List<Account> list() {
        Map<Long,String> names = new HashMap<>();
        companies.findAll().forEach(c -> names.put(c.getId(), c.getName()));
        return users.findAllByRoleOrderByEmail(Role.HR).stream()
                .map(u -> new Account(u.getId(), u.getEmail(), u.getCompanyId(),
                        names.get(u.getCompanyId()), u.isEnabled())).toList();
    }

    @PutMapping("/{id}")
    @Transactional
    public void changeAccess(@PathVariable Long id, @RequestParam boolean enabled) {
        var user = users.findByIdForUpdate(id).filter(u -> u.getRole() == Role.HR)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (enabled != user.isEnabled()) {
            user.setEnabled(enabled);
            user.setTokenVersion(user.getTokenVersion() + 1);
        }
    }
}
