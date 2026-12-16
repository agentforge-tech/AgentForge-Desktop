package com.agentforge.backend.modules.gateway.domain.dto;

import lombok.Data;

/** 网关内部候选渠道，含服务端凭据；禁止直接作为客户端响应。 */
@Data
public class GatewayChannelDto {
    private Long id;
    private Long groupId;
    private Integer priority;
    private Integer weight;
    private Integer maxRetries;
    private String upstreamModelName;
    private String protocol;
    private String baseUrl;
    private String apiKeyCipher;
    private Integer timeoutMs;
}
