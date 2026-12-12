package com.agentforge.backend.modules.channel.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ChannelRouteDto")
public class ChannelRouteDto
        extends com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo {
    private String upstreamModelName;
}
