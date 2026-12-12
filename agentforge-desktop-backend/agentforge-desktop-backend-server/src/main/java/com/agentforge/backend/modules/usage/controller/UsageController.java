package com.agentforge.backend.modules.usage.controller;

import org.springframework.web.bind.annotation.*;
import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.domain.common.pager.PageResult;

import java.util.List;

import javax.servlet.http.*;
import com.agentforge.backend.modules.usage.service.*;
import com.agentforge.backend.modules.usage.domain.req.*;
import com.agentforge.backend.modules.usage.domain.vo.*;
import com.agentforge.backend.modules.usage.domain.pojo.*;

@RestController
public class UsageController {
    private final IUsageService service;

    public UsageController(IUsageService s) {
        service = s;
    }

    @GetMapping("/admin/api/usage/list")
    public ResponseResult<PageResult<List<UsageVo>>> list(UsageQueryReq req) {
        return ResponseResult.success(service.page(req));
    }

    @GetMapping("/admin/api/usage/export")
    public void export(UsageQueryReq req, HttpServletResponse response) throws java.io.IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=usage.csv");
        service.exportCsv(req, response.getWriter());
    }
}