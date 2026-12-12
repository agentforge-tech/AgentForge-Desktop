package com.agentforge.backend.modules.gateway.domain.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 模型计费所需的积分账户快照，不暴露后台表对象。 */
@Data
public class GatewayCreditAccountDto {
    private BigDecimal creditsBalance;
    private Integer unlimited;
}
