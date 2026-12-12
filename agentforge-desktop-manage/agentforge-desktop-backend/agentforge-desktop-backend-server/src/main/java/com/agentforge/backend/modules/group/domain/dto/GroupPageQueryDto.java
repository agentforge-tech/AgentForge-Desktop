package com.agentforge.backend.modules.group.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "GroupPageQueryDto")
public class GroupPageQueryDto {
    private Integer currentPage;
    private Integer pageSize;
    private String keyword;
    private String status;
}
