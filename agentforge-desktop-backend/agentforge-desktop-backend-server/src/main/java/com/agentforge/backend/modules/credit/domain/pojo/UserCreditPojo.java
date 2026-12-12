package com.agentforge.backend.modules.credit.domain.pojo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="UserCreditPojo")
public class UserCreditPojo {
 private Long id;
 private Long userId;
 private BigDecimal creditsBalance;
 private Integer unlimited;
 private Date createTime;
 private Date updateTime;
 private Integer isDeleted;

}
