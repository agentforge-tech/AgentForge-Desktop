package com.agentforge.backend.modules.gateway.service;

import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayReservation;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayUsageDto;

import java.math.BigDecimal;
import java.util.Map;

/** 网关计量与账务契约，预扣与结算实现在 backend-model 中，通过后台数据端口完成持久化。 */
public interface IGatewayBillingService {
    /** 按模型倍率将计费 token 折算为积分。 */
    BigDecimal credits(long tokens, GatewayModelDto model);

    /** 调用上游之前锁定账户并预扣积分。 */
    GatewayReservation reserve(long userId, BigDecimal amount, boolean free);

    /** 未完整完成时退回预扣。 */
    void refund(GatewayReservation reservation);

    /** 按请求号幂等结算并写入流水，重复结算返回 false。 */
    boolean settle(GatewayReservation reservation, GatewayUsageDto usage);

    /**
     * 记录失败请求的用量明细（不扣积分，幂等）：status=FAILED，用于用量监控展示失败原因。
     */
    void recordFailure(GatewayUsageDto usage);

    /** 归一化上游 usage，缺失时使用估算值，结果不直接对客户端公开。 */
    GatewayUsageDto metering(GatewayModelDto model, Map<String, Object> raw,
                            int estimatedInput, int estimatedOutput);
}
