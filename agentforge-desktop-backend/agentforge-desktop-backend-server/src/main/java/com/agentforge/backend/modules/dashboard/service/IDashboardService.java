package com.agentforge.backend.modules.dashboard.service;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.*;
import com.agentforge.backend.domain.common.pager.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.math.*;

import com.agentforge.backend.modules.dashboard.domain.vo.*;
import com.agentforge.backend.modules.dashboard.domain.dto.*;
import com.agentforge.backend.modules.dashboard.dao.*;
import com.agentforge.backend.modules.usage.domain.req.UsageQueryReq;
import com.agentforge.backend.modules.usage.service.IUsageService;
import com.agentforge.backend.modules.user.dao.UserDao;
import com.agentforge.backend.modules.channel.dao.ChannelDao;
import com.agentforge.backend.modules.credit.service.ICreditService;

public interface IDashboardService {
    UsageAggregateVo overview(UsageQueryReq req);

    List<UsageAggregateVo> aggregate(String type, UsageQueryReq req);

    UserDashboardVo user(Long id, UsageQueryReq req);
}