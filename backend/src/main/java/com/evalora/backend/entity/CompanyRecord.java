package com.evalora.backend.entity;

import com.evalora.backend.security.EvaloraPrincipal;
import com.evalora.backend.entity.enums.Role;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.FilterDef;
import org.hibernate.annotations.ParamDef;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.function.Supplier;

@MappedSuperclass
@Getter
@FilterDef(name="workspace", autoEnabled=true, applyToLoadByKey=true,
        defaultCondition="(:tenant = 0 or company_id = :tenant)",
        parameters=@ParamDef(name="tenant", type=Long.class, resolver=CompanyRecord.Scope.class))
public abstract class CompanyRecord extends BaseEntity {
    @Column(name="company_id", updatable=false)
    private Long companyId;

    // Login, bootstrap and central administration need global identity lookup.
    public static class Scope implements Supplier<Long> {
        public Long get() {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof EvaloraPrincipal principal
                    && principal.getRole() != Role.ADMIN) {
                return java.util.Objects.requireNonNull(principal.getCompanyId());
            }
            return 0L;
        }
    }

    public void associate(Company company) {
        if (getId() != null) throw new IllegalStateException("Cannot transfer company records");
        companyId = company.getId();
    }

    @PrePersist
    protected void assignWorkspace() {
        long scope = new Scope().get();
        if (scope != 0) companyId = scope;
        else if (companyId == null && !(this instanceof User u && u.getRole() == Role.ADMIN))
            companyId = 1L; // original workspace seeders
    }
}
