package com.agentforge.backend.modules.model.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.List;

@Data
@Schema(description = "ModelProjectionVo")
public class ModelProjectionVo {
    private Long modelId;
    private String code;
    private String displayName;
    private Boolean supportsImage;
    private Boolean supportsTool;
    private Boolean free;
    private String priceLabel;
    private List<String> tags;
}
