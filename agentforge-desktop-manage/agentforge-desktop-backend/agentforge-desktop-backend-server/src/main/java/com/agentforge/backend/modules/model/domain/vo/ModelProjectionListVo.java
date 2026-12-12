package com.agentforge.backend.modules.model.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.List;

@Data
@Schema(description = "ModelProjectionListVo")
public class ModelProjectionListVo {
    private List<ModelProjectionVo> models;
}
