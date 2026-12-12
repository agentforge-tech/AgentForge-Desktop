package com.agentforge.backend.modules.channel.domain.req;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ChannelModelUpsertReq")
public class ChannelModelUpsertReq {
 private Long id;
 @JsonAlias("channel_id")
 private Long channelId;
 @JsonAlias("model_code")
 private String modelCode;
 @JsonAlias("upstream_model_name")
 private String upstreamModelName;
 private Integer enabled;

}
