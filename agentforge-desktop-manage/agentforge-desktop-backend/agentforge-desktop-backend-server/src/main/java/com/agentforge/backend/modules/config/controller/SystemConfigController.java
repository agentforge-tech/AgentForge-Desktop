package com.agentforge.backend.modules.config.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.modules.config.domain.req.SystemConfigUpdateReq;
import com.agentforge.backend.modules.config.domain.vo.SystemConfigVo;
import com.agentforge.backend.modules.config.service.ISystemConfigService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import javax.annotation.Resource;

/** 系统配置管理接口：查询与更新运行时可调配置。 */
@RestController
public class SystemConfigController {
    @Resource
    private ISystemConfigService systemConfigService;

    @GetMapping("/admin/api/config/list")
    public ResponseResult<List<SystemConfigVo>> list() {
        return ResponseResult.success(systemConfigService.list());
    }

    @PostMapping("/admin/api/config/update")
    public ResponseResult<Void> update(@RequestBody SystemConfigUpdateReq req) {
        systemConfigService.update(req);
        return ResponseResult.success();
    }
}
