package com.agentforge.backend.modules.channel.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ChannelModelCandidateVo")
public class ChannelModelCandidateVo {
    /** 模型编码（与上游真实模型名一致）。 */
    private String modelCode;

    /** 上游真实模型名。 */
    private String upstreamModelName;
}
