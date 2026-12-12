package com.agentforge.backend.modules.channel.domain.req;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ChannelUpsertReq")
public class ChannelUpsertReq {
 private Long id;
 @JsonAlias("group_id")
 private Long groupId;
 private String name;
 private String provider;
 private String protocol;
 @JsonAlias("base_url")
 private String baseUrl;
 @JsonAlias("timeout_ms")
 private Integer timeoutMs;
 @JsonAlias("max_retries")
 private Integer maxRetries;
 private Integer priority;
 private Integer weight;
 private String status;
 private String remark;
 @JsonAlias("api_key")
 private String apiKey;

}
