package com.agentforge.backend.modules.gateway.domain.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 网关与计费实现之间传递的调用计量快照，由后台实现转换为持久化实体。 */
@Data
public class GatewayUsageDto {
    private String requestId;
    private Long userId;
    private Long modelId;
    private Long groupId;
    private Long channelId;
    private String modelCode;
    private Integer inputTokens;
    private Integer cachedTokens;
    private Integer cacheCreationTokens;
    private Integer outputTokens;
    private Integer reasoningTokens;
    private Integer totalTokens;
    private Integer isFree;
    private Integer billedTokens;
    private BigDecimal creditMultiplier;
    private BigDecimal credits;
    private BigDecimal creditsCharged;
    private BigDecimal cost;
    private Integer estimated;
    private String status;
    private Integer latencyMs;
    private Integer httpStatus;
    private Integer stream;
    private String upstreamRequestId;
    private String errorMsg;
    /** 失败详情：原因、尝试次数、上游响应片段等，用于用量监控排查。 */
    private String logInfo;
}
