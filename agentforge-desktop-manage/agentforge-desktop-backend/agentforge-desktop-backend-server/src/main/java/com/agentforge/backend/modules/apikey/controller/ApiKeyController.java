package com.agentforge.backend.modules.apikey.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.modules.apikey.domain.pojo.*;
import com.agentforge.backend.modules.apikey.domain.vo.*;
import com.agentforge.backend.modules.apikey.service.*;
import com.agentforge.backend.modules.user.domain.vo.UserVo;

import org.springframework.web.bind.annotation.*;

import javax.servlet.http.*;

@RestController
public class ApiKeyController {
    private final IApiKeyService service;

    public ApiKeyController(IApiKeyService s) {
        service = s;
    }

    private Long user(HttpServletRequest r) {
        return ((UserVo) r.getAttribute("platform.user")).getId();
    }

    @PostMapping("/admin/api/user/{id}/api-key/reset")
    public ResponseResult<ApiKeyResetVo> resetAdmin(@PathVariable Long id) {
        return ResponseResult.success(service.reset(id));
    }

    @PostMapping("/open/v1/desktop/api-key/reset")
    public ResponseResult<ApiKeyResetVo> reset(HttpServletRequest r) {
        return ResponseResult.success(service.reset(user(r)));
    }

    @GetMapping("/open/v1/desktop/api-key")
    public ResponseResult<ApiKeyVo> key(HttpServletRequest r) {
        return ResponseResult.success(service.info(user(r)));
    }
}
