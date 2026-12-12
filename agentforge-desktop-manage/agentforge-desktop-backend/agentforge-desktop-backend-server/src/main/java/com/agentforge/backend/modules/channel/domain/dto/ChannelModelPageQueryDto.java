package com.agentforge.backend.modules.channel.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ChannelModelPageQueryDto")
public class ChannelModelPageQueryDto {
    private Integer currentPage;
    private Integer pageSize;
    private String keyword;
    private String status;
    private Long channelId;
    private String modelCode;
}
