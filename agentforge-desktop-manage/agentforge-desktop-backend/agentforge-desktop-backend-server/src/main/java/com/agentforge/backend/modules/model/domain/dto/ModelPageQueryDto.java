package com.agentforge.backend.modules.model.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ModelPageQueryDto")
public class ModelPageQueryDto {
    private Integer currentPage;
    private Integer pageSize;
    private String keyword;
    private String status;
    private Long groupId;
}
