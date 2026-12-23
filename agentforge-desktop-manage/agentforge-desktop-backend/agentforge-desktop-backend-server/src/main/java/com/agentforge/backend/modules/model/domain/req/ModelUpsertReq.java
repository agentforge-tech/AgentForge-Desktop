package com.agentforge.backend.modules.model.domain.req;

import com.fasterxml.jackson.annotation.JsonAlias;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;

@Data
@Schema(description = "ModelUpsertReq")
public class ModelUpsertReq {
    private Long id;

    @JsonAlias("group_id")
    private Long groupId;

    private String code;

    @JsonAlias("display_name")
    private String displayName;

    private Integer free;

    @JsonAlias("input_price")
    private BigDecimal inputPrice;

    @JsonAlias("cached_input_price")
    private BigDecimal cachedInputPrice;

    @JsonAlias("cache_creation_price")
    private BigDecimal cacheCreationPrice;

    @JsonAlias("output_price")
    private BigDecimal outputPrice;

    @JsonAlias("cache_ratio")
    private BigDecimal cacheRatio;

    @JsonAlias("credit_multiplier")
    private BigDecimal creditMultiplier;

    @JsonAlias("supports_image")
    private Integer supportsImage;

    @JsonAlias("supports_tool")
    private Integer supportsTool;

    /** 模型参数 JSON 字符串：{"maxInputKTokens":362,"maxOutputKTokens":16}，为空表示按注册表推断。 */
    private String modelParam;

    private String tags;
    private Integer sort;
    private String status;
    private String remark;
}
