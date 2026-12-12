package com.agentforge.backend.modules.auth.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.modules.auth.domain.req.LoginReq;
import com.agentforge.backend.modules.auth.domain.vo.LoginVo;
import com.agentforge.backend.modules.auth.service.IAuthService;
import com.agentforge.backend.modules.user.domain.vo.UserVo;

import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;

/** 认证入口：管理员与桌面用户共用登录流程，管理员入口仅允许固定账号 admin。 */
@RestController
public class AuthController {
    private final IAuthService service;

    public AuthController(IAuthService s) {
        service = s;
    }

    /** 根据访问路径区分登录入口，校验账号密码后返回登录 Token 和用户信息。 */
    @PostMapping({"/admin/api/auth/login", "/open/v1/auth/login"})
    public ResponseResult<LoginVo> login(@RequestBody LoginReq req, HttpServletRequest r) {
        return ResponseResult.success(service.login(req, r.getRequestURI().startsWith("/admin/")));
    }

    /** 返回当前管理员的脱敏信息；用户视图由认证拦截器校验后写入请求属性。 */
    @GetMapping("/admin/api/auth/me")
    public ResponseResult<UserVo> me(HttpServletRequest r) {
        return ResponseResult.success((UserVo) r.getAttribute("platform.user"));
    }
}
