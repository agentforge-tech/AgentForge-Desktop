package com.agentforge.backend.modules.credit.domain.vo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="CreditVo")
public class CreditVo {
 private BigDecimal creditsBalance;
 private Boolean unlimited;
 private Boolean exhausted;
 private Long tokensUsed;

}
