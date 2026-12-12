package com.agentforge.backend.modules.gateway.domain.dto;

import java.math.BigDecimal;

/** 单次调用的预扣凭据；免费或不限积分时金额为零。 */
public final class GatewayReservation {
    public final long userId;
    public final BigDecimal amount;
    public final boolean uncharged;

    public GatewayReservation(long userId, BigDecimal amount, boolean uncharged) {
        this.userId = userId;
        this.amount = amount;
        this.uncharged = uncharged;
    }
}
