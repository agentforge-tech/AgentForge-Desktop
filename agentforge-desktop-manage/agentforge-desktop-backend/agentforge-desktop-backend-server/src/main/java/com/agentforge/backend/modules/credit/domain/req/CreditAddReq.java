package com.agentforge.backend.modules.credit.domain.req;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;

@Data
@Schema(description = "CreditAddReq")
public class CreditAddReq {
    private BigDecimal credits;
    private String source;
    private String remark;
}
