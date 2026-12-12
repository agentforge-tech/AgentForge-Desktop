package com.agentforge.backend.modules.model.domain.dto;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ModelPageQueryDto")
public class ModelPageQueryDto {
 private Integer currentPage;
 private Integer pageSize;
 private String keyword;
 private String status;
 private Long groupId;

}
