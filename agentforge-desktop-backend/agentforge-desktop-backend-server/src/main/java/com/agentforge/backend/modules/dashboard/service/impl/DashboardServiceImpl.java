package com.agentforge.backend.modules.dashboard.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.dao.ChannelDao;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo;
import com.agentforge.backend.modules.credit.service.ICreditService;
import com.agentforge.backend.modules.dashboard.dao.DashboardDao;
import com.agentforge.backend.modules.dashboard.domain.dto.UsageAggregateDto;
import com.agentforge.backend.modules.dashboard.domain.vo.UsageAggregateVo;
import com.agentforge.backend.modules.dashboard.domain.vo.UserDashboardVo;
import com.agentforge.backend.modules.dashboard.service.IDashboardService;
import com.agentforge.backend.modules.usage.domain.req.UsageQueryReq;
import com.agentforge.backend.modules.usage.service.IUsageService;
import com.agentforge.backend.modules.user.dao.UserDao;
import com.agentforge.backend.modules.user.domain.pojo.UserPojo;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
public class DashboardServiceImpl implements IDashboardService {

    private final DashboardDao dao;
    private final IUsageService usage;
    private final UserDao users;
    private final ChannelDao channels;
    private final ICreditService credits;

    public DashboardServiceImpl(
            DashboardDao d,
            IUsageService u,
            UserDao users,
            ChannelDao channels,
            ICreditService credits) {
        dao = d;
        usage = u;
        this.users = users;
        this.channels = channels;
        this.credits = credits;
    }

    public UsageAggregateVo overview(UsageQueryReq req) {
        List<UsageAggregateVo> list = aggregate("overview", req);
        return list.isEmpty() ? new UsageAggregateVo() : list.get(0);
    }

    public List<UsageAggregateVo> aggregate(String type, UsageQueryReq req) {
        String dimension = dimensionOf(type, req);
        List<UsageAggregateVo> result = new ArrayList<UsageAggregateVo>();
        for (UsageAggregateDto p : dao.aggregate(usage.query(req), dimension)) {
            UsageAggregateVo vo = copy(p, UsageAggregateVo.class);
            vo.setCacheHitRate(
                    p.getInputTokens() == 0
                            ? 0
                            : p.getCachedTokens().doubleValue() / p.getInputTokens());
            vo.setEstimatedRate(
                    p.getRequests() == 0
                            ? 0
                            : p.getEstimatedRequests().doubleValue() / p.getRequests());
            if (type.equals("top-users")) {
                UserPojo user = users.selectById(Long.valueOf(p.getLabel()));
                vo.setName(user == null ? p.getLabel() : user.getUsername());
            }
            if (type.equals("channels")) {
                ChannelPojo c = channels.selectById(Long.valueOf(p.getLabel()));
                vo.setName(c == null ? p.getLabel() : c.getName());
            }
            result.add(vo);
        }
        if (type.startsWith("top-")) {
            String metric =
                    req.getMetric() == null
                            ? (type.equals("top-users") ? "credits" : "calls")
                            : req.getMetric();
            java.util.function.Function<UsageAggregateVo, BigDecimal> value =
                    metricOf(metric);
            result.sort(
                    (a, b) -> value.apply(b).compareTo(value.apply(a)));
            Integer limit = req.getLimit() == null ? Integer.valueOf(10) : req.getLimit();
            if (limit < 1 || limit > 100) {
                throw PlatformException.bad("排名条数须为 1~100");
            }
            return result.subList(0, Math.min(limit, result.size()));
        }
        return result;
    }

    public UserDashboardVo user(Long id, UsageQueryReq req) {
        req.setUserId(id);
        UserDashboardVo vo = new UserDashboardVo();
        vo.setCredit(credits.account(id));
        vo.setTrend(aggregate("trend", req));
        vo.setByModel(aggregate("by-model", req));
        return vo;
    }

    private String dimensionOf(String type, UsageQueryReq req) {
        if ("overview".equals(type)) {
            return "'all'";
        }
        if ("trend".equals(type) || "cache".equals(type)) {
            return "DATE_FORMAT(l.create_time, '"
                    + ("hour".equals(req.getGranularity()) ? "%Y-%m-%d %H:00" : "%Y-%m-%d")
                    + "')";
        }
        if ("top-users".equals(type)) {
            return "l.user_id";
        }
        if ("top-models".equals(type) || "by-model".equals(type)) {
            return "l.model_code";
        }
        if ("channels".equals(type)) {
            return "l.channel_id";
        }
        throw PlatformException.bad("统计维度无效");
    }

    private java.util.function.Function<UsageAggregateVo, BigDecimal> metricOf(String metric) {
        if ("credits".equals(metric)) {
            return new java.util.function.Function<UsageAggregateVo, BigDecimal>() {
                @Override
                public BigDecimal apply(UsageAggregateVo v) {
                    return v.getCreditsCharged();
                }
            };
        }
        if ("tokens".equals(metric)) {
            return new java.util.function.Function<UsageAggregateVo, BigDecimal>() {
                @Override
                public BigDecimal apply(UsageAggregateVo v) {
                    return BigDecimal.valueOf(v.getTotalTokens());
                }
            };
        }
        if ("calls".equals(metric)) {
            return new java.util.function.Function<UsageAggregateVo, BigDecimal>() {
                @Override
                public BigDecimal apply(UsageAggregateVo v) {
                    return BigDecimal.valueOf(v.getRequests());
                }
            };
        }
        throw PlatformException.bad("排序指标无效");
    }
}
