package com.agentforge.backend.modules.model.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ModelCopyVo")
public class ModelCopyVo {

    private ModelVo model;

    @Schema(description = "同步复制的渠道映射数量")
    private Integer mappingCount;
}
