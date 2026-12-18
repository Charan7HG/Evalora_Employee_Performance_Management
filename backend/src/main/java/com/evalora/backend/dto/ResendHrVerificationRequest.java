package com.evalora.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResendHrVerificationRequest(
        @NotBlank(message = "Work email is required.")
        @Email(message = "A valid work email address is required.")
        @Size(max = 255, message = "Work email must be at most 255 characters.")
        String workEmail) {

    public ResendHrVerificationRequest {
        workEmail = workEmail == null ? null : workEmail.trim();
    }
}
