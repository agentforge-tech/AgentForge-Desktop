package com.agentforge.backend.modules.model.domain.req;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ModelCopyReq")
public class ModelCopyReq {

    @Schema(description = "新模型编码；留空时自动使用「源编码-copy」并在冲突时递增后缀")
    private String code;

    @Schema(description = "新展示名称；留空时沿用源模型")
    private String displayName;
}
