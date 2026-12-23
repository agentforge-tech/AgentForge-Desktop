package com.agentforge.backend.modules.model.domain.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Schema(description = "ModelPojo")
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

    /**
     * 模型参数（JSON 对象，与桌面端 modelParam 结构对齐）。
     *
     * <p>可扩展多个参数；为空表示由客户端按模型注册表推断。当前支持 maxInputKTokens / maxOutputKTokens（单位 K）。
     */
    private String modelParam;

    private String tags;
    private Integer sort;
    private String status;
    private String remark;
    private Date createTime;
    private Date updateTime;
    private Integer isDeleted;
}
