package com.evalora.backend.dto;

import jakarta.validation.constraints.NotBlank;

public record VerifyHrEmailRequest(
        @NotBlank(message = "Verification token is required.")
        String token) {
}
