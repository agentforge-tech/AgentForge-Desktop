package com.agentforge.backend.modules.usage.domain.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Schema(description = "UsageLogPojo")
public class UsageLogPojo {
    private Long id;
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
    /** 失败详情快照：reason/attempts/upstreamSnapshot，便于按请求号追溯。 */
    private String logInfo;
    private Date createTime;
}
