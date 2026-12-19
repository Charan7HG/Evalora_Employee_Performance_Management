package com.evalora.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import java.util.Locale;

@Entity
@Table(name="companies")
@Getter
public class Company {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    private String name;
    @Column(nullable=false, unique=true)
    private String normalizedName;

    protected Company() {}

    public Company(String input) {
        name = java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFC)
                .replaceAll("(?U)\\s+", " ").trim();
        if (name.isBlank()) throw new IllegalArgumentException("Company name required");
        normalizedName = "company:" + name.toLowerCase(Locale.ROOT);
    }
}
