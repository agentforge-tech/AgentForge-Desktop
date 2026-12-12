package com.agentforge.backend.modules.gateway.domain.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 网关所需的模型身份与计费配置快照，不绑定后台管理 VO 或数据库实体。 */
@Data
public class GatewayModelDto {
    private Long id;
    private Long groupId;
    private String code;
    private Integer free;
    private BigDecimal inputPrice;
    private BigDecimal cachedInputPrice;
    private BigDecimal cacheCreationPrice;
    private BigDecimal outputPrice;
    private BigDecimal cacheRatio;
    private BigDecimal creditMultiplier;
}
