package com.evalora.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Public HR registration payload. The account is not created here: the request
 * must first verify its work email and then be approved by an existing HR
 * administrator.
 */
public record RegisterHrRequest(
        @NotBlank(message = "Full name is required.")
        @Size(max = 150, message = "Full name must be at most 150 characters.")
        String fullName,

        @NotBlank(message = "Work email is required.")
        @Email(message = "A valid work email address is required.")
        @Size(max = 255, message = "Work email must be at most 255 characters.")
        String workEmail,

        @NotBlank(message = "Organization name is required.")
        @Size(max = 150, message = "Organization name must be at most 150 characters.")
        String organizationName,

        @NotBlank(message = "Password is required.")
        String password,

        @NotBlank(message = "Password confirmation is required.")
        String confirmPassword) {

    public RegisterHrRequest {
        fullName = fullName == null ? null : fullName.trim();
        workEmail = workEmail == null ? null : workEmail.trim();
        organizationName = organizationName == null ? null : organizationName.trim();
    }
}
