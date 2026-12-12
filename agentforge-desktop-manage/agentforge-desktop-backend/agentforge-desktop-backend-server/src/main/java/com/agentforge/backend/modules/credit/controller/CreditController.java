package com.agentforge.backend.modules.credit.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.credit.domain.pojo.*;
import com.agentforge.backend.modules.credit.domain.req.*;
import com.agentforge.backend.modules.credit.domain.vo.*;
import com.agentforge.backend.modules.credit.service.*;
import com.agentforge.backend.modules.user.domain.vo.UserVo;

import org.springframework.web.bind.annotation.*;

import java.util.List;

import javax.servlet.http.*;

@RestController
public class CreditController {
    private final ICreditService service;

    public CreditController(ICreditService s) {
        service = s;
    }

    private Long user(HttpServletRequest r) {
        return ((UserVo) r.getAttribute("platform.user")).getId();
    }

    @PostMapping("/admin/api/user/{id}/credit-add")
    public ResponseResult<Void> add(@PathVariable Long id, @RequestBody CreditAddReq req) {
        service.add(id, req);
        return ResponseResult.success();
    }

    @PostMapping("/admin/api/user/{id}/unlimited")
    public ResponseResult<Void> unlimited(
            @PathVariable Long id, @RequestBody CreditUnlimitedReq req) {
        service.unlimited(id, req);
        return ResponseResult.success();
    }

    @GetMapping("/admin/api/user/{id}/credit-record/list")
    public ResponseResult<PageResult<List<CreditRecordVo>>> records(
            @PathVariable Long id, CreditRecordPageQueryReq req) {
        return ResponseResult.success(service.records(id, req));
    }

    @GetMapping("/open/v1/desktop/credit")
    public ResponseResult<CreditVo> credit(HttpServletRequest r) {
        return ResponseResult.success(service.account(user(r)));
    }
}
