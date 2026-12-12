package com.agentforge.backend.modules.credit.domain.dto;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="CreditRecordPageQueryDto")
public class CreditRecordPageQueryDto {
 private Long userId;
 private Integer currentPage;
 private Integer pageSize;
 private String start;
 private String end;
 private String source;

}
