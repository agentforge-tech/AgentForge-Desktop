package com.agentforge.backend.modules.credit.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;

@Data
@Schema(description = "CreditVo")
public class CreditVo {
    private BigDecimal creditsBalance;
    private Boolean unlimited;
    private Boolean exhausted;
    private Long tokensUsed;
}
