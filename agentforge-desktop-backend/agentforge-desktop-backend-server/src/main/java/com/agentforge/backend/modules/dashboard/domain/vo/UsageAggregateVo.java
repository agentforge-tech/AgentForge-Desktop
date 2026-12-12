package com.agentforge.backend.modules.dashboard.domain.vo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UsageAggregateVo")
public class UsageAggregateVo {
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
 private String name;
 private Double cacheHitRate;
 private Double estimatedRate;

}
