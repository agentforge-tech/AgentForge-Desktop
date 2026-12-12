package com.agentforge.backend.modules.channel.domain.pojo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ChannelPojo")
public class ChannelPojo {
 private Long id;
 private Long groupId;
 private String name;
 private String provider;
 private String protocol;
 private String baseUrl;
 private String apiKeyCipher;
 private Integer timeoutMs;
 private Integer maxRetries;
 private Integer priority;
 private Integer weight;
 private String status;
 private String remark;
 private Date createTime;
 private Date updateTime;
 private Integer isDeleted;

}
