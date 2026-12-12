package com.agentforge.backend.modules.dashboard.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;

@Data
@Schema(description = "UsageAggregateDto")
public class UsageAggregateDto {
    private String label;
    private Long requests;
    private Long inputTokens;
    private Long outputTokens;
    private Long totalTokens;
    private Long cachedTokens;
    private Long billedTokens;
    private BigDecimal credits;
    private BigDecimal creditsCharged;
    private BigDecimal cost;
    private BigDecimal latencyMs;
    private Long activeUsers;
    private Long estimatedRequests;
    private Long freeRequests;
}
