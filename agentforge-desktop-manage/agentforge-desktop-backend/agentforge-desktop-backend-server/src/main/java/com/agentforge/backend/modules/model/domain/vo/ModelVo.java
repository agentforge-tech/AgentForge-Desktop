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

    /** 模型参数 JSON 字符串（maxInputKTokens / maxOutputKTokens，单位 K），为空表示按注册表推断。 */
    private String modelParam;

    private String tags;
    private Integer sort;
    private String status;
    private String remark;
    private Date createTime;
    private Date updateTime;
}
