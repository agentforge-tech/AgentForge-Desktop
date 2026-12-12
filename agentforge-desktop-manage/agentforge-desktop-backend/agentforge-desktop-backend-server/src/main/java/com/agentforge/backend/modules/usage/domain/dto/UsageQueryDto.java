package com.agentforge.backend.modules.usage.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.List;

@Data
@Schema(description = "UsageQueryDto")
public class UsageQueryDto {
    private Integer currentPage;
    private Integer pageSize;
    private Long userId;
    private Long channelId;
    private String modelCode;
    private String start;
    private String end;
    private String status;
    private String granularity;
    private String metric;
    private Integer limit;
    private List<String> modelCodes;
}
