package com.evalora.backend.dto;

import java.math.BigDecimal;

/**
 * Frozen HR KPI with employee feedback for context. Only HR supplies a scored
 * rating. Legacy manager fields are null and retained for API compatibility.
 */
public record HrAssessmentKpiResponse(
        Long employeeKpiId,
        Long kpiId,
        String name,
        String description,
        String category,
        String kpiType,
        BigDecimal weightage,
        Integer selfRating,
        String selfComment,
        Integer managerRating,
        String managerComment,
        Integer hrRating,
        String hrComment) {
}
