package com.evalora.backend.dto;

import jakarta.validation.constraints.Size;

public record RejectHrRegistrationRequest(
        @Size(max = 500, message = "Rejection reason must be at most 500 characters.")
        String reason) {
}
