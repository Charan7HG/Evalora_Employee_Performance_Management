package com.evalora.backend.dto;

import java.math.BigDecimal;

/** HR can read all submitted feedback and rate only HR-assessed KPIs. */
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
