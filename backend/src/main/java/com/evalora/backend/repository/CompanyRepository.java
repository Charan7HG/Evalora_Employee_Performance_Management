package com.evalora.backend.repository;

import com.evalora.backend.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface CompanyRepository extends JpaRepository<Company, Long> {
    Optional<Company> findByNormalizedName(String name);
}
