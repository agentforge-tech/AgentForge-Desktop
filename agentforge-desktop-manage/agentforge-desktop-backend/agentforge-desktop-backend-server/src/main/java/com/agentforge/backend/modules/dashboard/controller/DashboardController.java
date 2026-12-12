package com.agentforge.backend.modules.dashboard.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.modules.dashboard.domain.vo.*;
import com.agentforge.backend.modules.dashboard.service.*;
import com.agentforge.backend.modules.usage.domain.req.UsageQueryReq;

import org.springframework.web.bind.annotation.*;

import java.util.List;

import javax.servlet.http.*;

@RestController
public class DashboardController {
    private final IDashboardService service;

    public DashboardController(IDashboardService s) {
        service = s;
    }

    @GetMapping("/admin/api/dashboard/overview")
    public ResponseResult<UsageAggregateVo> overview(UsageQueryReq req) {
        return ResponseResult.success(service.overview(req));
    }

    @GetMapping("/admin/api/dashboard/{type}")
    public ResponseResult<List<UsageAggregateVo>> aggregate(
            @PathVariable String type, UsageQueryReq req) {
        return ResponseResult.success(service.aggregate(type, req));
    }

    @GetMapping("/admin/api/dashboard/user/{id}")
    public ResponseResult<UserDashboardVo> user(@PathVariable Long id, UsageQueryReq req) {
        return ResponseResult.success(service.user(id, req));
    }

    @GetMapping("/admin/api/usage/by-model")
    public ResponseResult<List<UsageAggregateVo>> models(UsageQueryReq req) {
        return ResponseResult.success(service.aggregate("by-model", req));
    }
}
