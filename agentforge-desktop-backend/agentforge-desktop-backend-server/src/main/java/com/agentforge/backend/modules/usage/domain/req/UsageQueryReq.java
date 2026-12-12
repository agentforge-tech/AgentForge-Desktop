package com.agentforge.backend.modules.usage.domain.req;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UsageQueryReq")
public class UsageQueryReq {
 @JsonAlias("current_page")
 private Integer currentPage;
 @JsonAlias("page_size")
 private Integer pageSize;
 @JsonAlias("user_id")
 private Long userId;
 @JsonAlias("channel_id")
 private Long channelId;
 @JsonAlias("model_code")
 private String modelCode;
 private String start;
 private String end;
 private String status;
 private String granularity;
 private String metric;
 private Integer limit;
 public void setPage(Integer page){this.currentPage=page;}
}
