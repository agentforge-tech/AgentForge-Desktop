package com.agentforge.backend.modules.dashboard.service;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.*;
import com.agentforge.backend.domain.common.pager.*;
import com.agentforge.backend.modules.dashboard.dao.*;
import com.agentforge.backend.modules.dashboard.domain.dto.*;
import com.agentforge.backend.modules.dashboard.domain.vo.*;
import com.agentforge.backend.modules.usage.domain.req.UsageQueryReq;

import java.math.*;
import java.util.*;

public interface IDashboardService {
    UsageAggregateVo overview(UsageQueryReq req);

    List<UsageAggregateVo> aggregate(String type, UsageQueryReq req);

    UserDashboardVo user(Long id, UsageQueryReq req);
}
