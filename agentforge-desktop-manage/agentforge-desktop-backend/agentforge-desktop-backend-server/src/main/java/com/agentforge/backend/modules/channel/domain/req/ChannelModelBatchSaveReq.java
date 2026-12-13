package com.agentforge.backend.modules.channel.domain.req;

import com.fasterxml.jackson.annotation.JsonAlias;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.List;

@Data
@Schema(description = "ChannelModelBatchSaveReq")
public class ChannelModelBatchSaveReq {
    @JsonAlias("channel_id")
    private Long channelId;

    /** 待保存的模型编码/上游真实名称列表；模型编码与上游名称一致。 */
    private List<ChannelModelUpsertReq> models;
}
