package com.agentforge.backend.modules.gateway.store;

import com.agentforge.backend.modules.gateway.domain.dto.GatewayCreditAccountDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayUsageDto;

import java.math.BigDecimal;

/** 模型账务持久化端口；调用方负责事务，后台实现必须使用同一数据源参与该事务。 */
public interface IGatewayBillingStore {
    /** 锁定积分账户，必须在业务事务中调用。 */
    GatewayCreditAccountDto lockAccount(long userId);
    void changeBalance(long userId, BigDecimal delta);
    boolean usageExists(String requestId);
    void saveUsage(GatewayUsageDto usage);
    void record(Long userId, BigDecimal amount, String type, String source, String requestId, String remark);
}
