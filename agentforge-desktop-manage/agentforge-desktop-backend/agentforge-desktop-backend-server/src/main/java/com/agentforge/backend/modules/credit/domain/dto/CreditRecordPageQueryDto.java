package com.agentforge.backend.modules.credit.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "CreditRecordPageQueryDto")
public class CreditRecordPageQueryDto {
    private Long userId;
    private Integer currentPage;
    private Integer pageSize;
    private String start;
    private String end;
    private String source;
}
