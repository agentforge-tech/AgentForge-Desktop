package com.agentforge.backend.modules.channel.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ChannelChatTestVo")
public class ChannelChatTestVo {
    private Boolean success;
    private Integer httpStatus;
    private String message;
    private String model;
    private String content;
    private Long latencyMs;
}
