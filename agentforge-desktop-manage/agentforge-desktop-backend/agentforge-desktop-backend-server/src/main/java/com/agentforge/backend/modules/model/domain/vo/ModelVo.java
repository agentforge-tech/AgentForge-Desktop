package com.agentforge.backend.modules.model.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Schema(description = "ModelVo")
public class ModelVo {
    private Long id;
    private Long groupId;

    private String groupName;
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
}
