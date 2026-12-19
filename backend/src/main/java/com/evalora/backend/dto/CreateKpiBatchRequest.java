package com.evalora.backend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record CreateKpiBatchRequest(
        @NotEmpty(message = "Select at least one KPI.")
        List<@Valid CreateKpiRequest> kpis) {
}
