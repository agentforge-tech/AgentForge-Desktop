package com.agentforge.backend.modules.usage.domain.vo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UsageVo")
public class UsageVo {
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
 private Date createTime;
 private String username;
 private String channelName;

}
