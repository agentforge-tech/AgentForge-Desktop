package com.agentforge.backend.modules.usage.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.usage.domain.req.UsageQueryReq;
import com.agentforge.backend.modules.usage.domain.vo.UsageVo;
import com.agentforge.backend.modules.usage.service.IUsageService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletResponse;

/** 用量明细查询及 CSV 导出入口。 */
@RestController
public class UsageController {
    @Resource
    private IUsageService usageService;

    @GetMapping("/admin/api/usage/list")
    public ResponseResult<PageResult<List<UsageVo>>> list(UsageQueryReq req) {
        return ResponseResult.success(usageService.page(req));
    }

    @GetMapping("/admin/api/usage/export")
    public void export(UsageQueryReq req, HttpServletResponse response) throws java.io.IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=usage.csv");
        usageService.exportCsv(req, response.getWriter());
    }
}
