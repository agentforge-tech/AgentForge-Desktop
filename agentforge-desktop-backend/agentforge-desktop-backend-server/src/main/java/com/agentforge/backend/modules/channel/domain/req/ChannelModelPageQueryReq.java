package com.agentforge.backend.modules.channel.domain.req;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ChannelModelPageQueryReq")
public class ChannelModelPageQueryReq {
 @JsonAlias("current_page")
 private Integer currentPage;
 @JsonAlias("page_size")
 private Integer pageSize;
 private String keyword;
 private String status;
 @JsonAlias("channel_id")
 private Long channelId;
 @JsonAlias("model_code")
 private String modelCode;
 public void setPage(Integer page){this.currentPage=page;}
}
