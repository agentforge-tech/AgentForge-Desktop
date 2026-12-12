package com.agentforge.backend.modules.model.domain.vo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ModelProjectionVo")
public class ModelProjectionVo {
 private String code;
 private String displayName;
 private Boolean supportsImage;
 private Boolean supportsTool;
 private Boolean free;
 private String priceLabel;
 private List<String> tags;

}
