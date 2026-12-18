package com.evalora.backend.dto;

import jakarta.validation.constraints.Size;

/**
 * Optional overrides when an existing HR administrator approves a verified
 * registration. When no employee code is supplied, the backend generates one.
 */
public record ApproveHrRegistrationRequest(
        @Size(max = 30, message = "Employee code must be at most 30 characters.")
        String employeeCode) {
}
