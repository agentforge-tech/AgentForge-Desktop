package com.agentforge.backend.modules.channel.domain.dto;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ChannelRouteDto")
public class ChannelRouteDto extends com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo {
 private String upstreamModelName;

}
