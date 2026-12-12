package com.agentforge.backend.modules.credit.domain.req;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="CreditAddReq")
public class CreditAddReq {
 private BigDecimal credits;
 private String source;
 private String remark;

}
