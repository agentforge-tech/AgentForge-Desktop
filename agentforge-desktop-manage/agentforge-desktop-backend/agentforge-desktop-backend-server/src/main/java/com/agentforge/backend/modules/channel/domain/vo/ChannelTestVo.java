package com.agentforge.backend.modules.channel.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ChannelTestVo")
public class ChannelTestVo {
    private Boolean success;
    private Integer httpStatus;
    private String message;
}
