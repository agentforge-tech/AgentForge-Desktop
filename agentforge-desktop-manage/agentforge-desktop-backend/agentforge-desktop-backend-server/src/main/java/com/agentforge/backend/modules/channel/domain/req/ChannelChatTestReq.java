package com.agentforge.backend.modules.channel.domain.req;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ChannelChatTestReq")
public class ChannelChatTestReq {
    /** 上游真实模型名称，测试时直接作为上游 model 参数。 */
    private String model;

    /** 测试问题，默认「你好」。 */
    private String prompt;

    /** 最大输出 token，默认 64，仅用于连通性验证。 */
    private Integer maxTokens;
}
