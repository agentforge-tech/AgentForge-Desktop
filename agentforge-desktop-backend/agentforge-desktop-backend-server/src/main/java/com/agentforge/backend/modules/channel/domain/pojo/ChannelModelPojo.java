package com.agentforge.backend.modules.channel.domain.pojo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ChannelModelPojo")
public class ChannelModelPojo {
 private Long id;
 private Long channelId;
 private String modelCode;
 private String upstreamModelName;
 private Integer enabled;
 private Date createTime;
 private Date updateTime;

}
