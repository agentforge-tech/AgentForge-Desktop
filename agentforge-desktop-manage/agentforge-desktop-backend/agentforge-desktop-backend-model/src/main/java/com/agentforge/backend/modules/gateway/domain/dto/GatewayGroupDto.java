package com.agentforge.backend.modules.gateway.domain.dto;

import lombok.Data;

/** 网关选道所需的分组标识及策略。 */
@Data
public class GatewayGroupDto {
    private Long id;
    private Integer strategy;
}
