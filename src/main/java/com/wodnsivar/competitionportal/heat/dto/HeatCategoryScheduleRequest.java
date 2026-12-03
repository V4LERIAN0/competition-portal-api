package com.wodnsivar.competitionportal.heat.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public record HeatCategoryScheduleRequest(
        @NotNull Long categoryId,
        LocalDateTime firstHeatTime,
        @jakarta.validation.constraints.Min(1) Integer capacity
) {
    public HeatCategoryScheduleRequest(Long categoryId, LocalDateTime firstHeatTime) {
        this(categoryId, firstHeatTime, null);
    }
}
