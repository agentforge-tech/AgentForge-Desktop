package com.agentforge.backend.modules.dashboard.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.List;

@Data
@Schema(description = "UserDashboardVo")
public class UserDashboardVo {
    private com.agentforge.backend.modules.credit.domain.vo.CreditVo credit;
    private List<UsageAggregateVo> trend;
    private List<UsageAggregateVo> byModel;
}
