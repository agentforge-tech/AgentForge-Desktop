package com.agentforge.backend.modules.channel.domain.req;

import com.fasterxml.jackson.annotation.JsonAlias;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ChannelModelUpsertReq")
public class ChannelModelUpsertReq {
    private Long id;

    @JsonAlias("channel_id")
    private Long channelId;

    @JsonAlias("model_code")
    private String modelCode;

    @JsonAlias("upstream_model_name")
    private String upstreamModelName;

    private Integer enabled;
}
