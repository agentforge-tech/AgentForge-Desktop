package com.agentforge.backend.modules.credit.domain.req;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "CreditUnlimitedReq")
public class CreditUnlimitedReq {
    private Boolean unlimited;
}
