package com.agentforge.backend.modules.channel.domain.vo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ChannelTestVo")
public class ChannelTestVo {
 private Boolean success;
 private Integer httpStatus;
 private String message;

}
