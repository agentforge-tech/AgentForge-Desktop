package com.agentforge.backend.modules.gateway.store;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;

import com.agentforge.backend.modules.credit.dao.UserCreditDao;
import com.agentforge.backend.modules.credit.domain.pojo.UserCreditPojo;
import com.agentforge.backend.modules.credit.service.ICreditService;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayCreditAccountDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayUsageDto;
import com.agentforge.backend.modules.usage.dao.UsageLogDao;
import com.agentforge.backend.modules.usage.domain.pojo.UsageLogPojo;

import org.springframework.stereotype.Repository;

import java.math.BigDecimal;

import javax.annotation.Resource;

/** 账务数据源适配：仅执行数据操作，预扣与结算规则由模型业务模块负责。 */
@Repository
public class GatewayBillingStoreImpl implements IGatewayBillingStore {
    @Resource
    private UserCreditDao userCreditDao;

    @Resource
    private UsageLogDao usageLogDao;

    @Resource
    private ICreditService creditService;

    @Override
    public GatewayCreditAccountDto lockAccount(long userId) {
        UserCreditPojo account = userCreditDao.lockByUserId(userId);
        return account == null ? null : copy(account, GatewayCreditAccountDto.class);
    }

    @Override
    public void changeBalance(long userId, BigDecimal delta) {
        userCreditDao.changeBalance(userId, delta);
    }

    @Override
    public boolean usageExists(String requestId) {
        return usageLogDao.selectByRequestId(requestId) != null;
    }

    @Override
    public void saveUsage(GatewayUsageDto usage) {
        usageLogDao.insert(copy(usage, UsageLogPojo.class));
    }

    @Override
    public void record(Long userId, BigDecimal amount, String type, String source,
                       String requestId, String remark) {
        creditService.record(userId, amount, type, source, requestId, remark);
    }
}
