package com.agentforge.backend.modules.credit.domain.pojo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="CreditRecordPojo")
public class CreditRecordPojo {
 private Long id;
 private Long userId;
 private BigDecimal changeCredits;
 private String type;
 private String source;
 private String requestId;
 private String remark;
 private Date createTime;

}
