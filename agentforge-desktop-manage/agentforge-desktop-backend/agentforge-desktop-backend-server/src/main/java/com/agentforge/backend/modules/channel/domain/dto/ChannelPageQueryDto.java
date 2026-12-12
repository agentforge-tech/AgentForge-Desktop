package com.agentforge.backend.modules.channel.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ChannelPageQueryDto")
public class ChannelPageQueryDto {
    private Integer currentPage;
    private Integer pageSize;
    private String keyword;
    private String status;
    private Long groupId;
}
