package com.agentforge.backend.modules.usage.domain.dto;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UsageQueryDto")
public class UsageQueryDto {
 private Integer currentPage;
 private Integer pageSize;
 private Long userId;
 private Long channelId;
 private String modelCode;
 private String start;
 private String end;
 private String status;
 private String granularity;
 private String metric;
 private Integer limit;
 private List<String> modelCodes;

}
