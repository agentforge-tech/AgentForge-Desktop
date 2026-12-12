package com.agentforge.backend.modules.user.controller;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.user.domain.req.ResetPasswordReq;
import com.agentforge.backend.modules.user.domain.req.UserPageQueryReq;
import com.agentforge.backend.modules.user.domain.req.UserUpsertReq;
import com.agentforge.backend.modules.user.domain.vo.UserSavedVo;
import com.agentforge.backend.modules.user.domain.vo.UserVo;
import com.agentforge.backend.modules.user.service.IUserService;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;

/** 用户管理接口：维护账号、密码与当前管理员操作边界。 */
@RestController
public class UserController {
    @Resource
    private IUserService userService;

    private Long currentUserId(HttpServletRequest request) {
        return ((UserVo) request.getAttribute("platform.user")).getId();
    }

    @GetMapping("/admin/api/user/list")
    public ResponseResult<PageResult<List<UserVo>>> list(UserPageQueryReq req) {
        return ResponseResult.success(userService.page(req));
    }

    @PostMapping("/admin/api/user/upsert")
    public ResponseResult<UserSavedVo> save(@RequestBody UserUpsertReq req, HttpServletRequest request) {
        if (java.util.Objects.equals(req.getId(), currentUserId(request))
                && req.getStatus() != null
                && !"ACTIVE".equals(req.getStatus())) {
            throw PlatformException.bad("不能禁用当前管理员");
        }
        return ResponseResult.success(userService.save(req));
    }

    @DeleteMapping("/admin/api/user/{id}")
    public ResponseResult<Void> delete(@PathVariable Long id, HttpServletRequest request) {
        userService.delete(id, currentUserId(request));
        return ResponseResult.success();
    }

    @PostMapping("/admin/api/user/{id}/reset-password")
    public ResponseResult<Void> password(@PathVariable Long id, @RequestBody ResetPasswordReq req) {
        userService.resetPassword(id, req);
        return ResponseResult.success();
    }
}
