package com.agentforge.backend.modules.model.domain.pojo;
import lombok.Data;import com.fasterxml.jackson.annotation.JsonAlias;import io.swagger.v3.oas.annotations.media.Schema;import java.math.BigDecimal;import java.util.Date;import java.time.LocalDateTime;import java.util.List;
@Data
@Schema(description="ModelPojo")
public class ModelPojo {
 private Long id;
 private Long groupId;
 private String code;
 private String displayName;
 private Integer free;
 private BigDecimal inputPrice;
 private BigDecimal cachedInputPrice;
 private BigDecimal cacheCreationPrice;
 private BigDecimal outputPrice;
 private BigDecimal cacheRatio;
 private BigDecimal creditMultiplier;
 private Integer supportsImage;
 private Integer supportsTool;
 private String tags;
 private Integer sort;
 private String status;
 private String remark;
 private Date createTime;
 private Date updateTime;
 private Integer isDeleted;

}
