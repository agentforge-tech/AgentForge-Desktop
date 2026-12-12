package com.agentforge.backend.modules.usage.domain.dto;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UsageDetailDto")
public class UsageDetailDto extends com.agentforge.backend.modules.usage.domain.pojo.UsageLogPojo {
 private String username;
 private String channelName;

}
