package com.agentforge.backend.modules.user.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "UserPageQueryDto")
public class UserPageQueryDto {
    private Integer currentPage;
    private Integer pageSize;
    private String keyword;
    private String status;
}
