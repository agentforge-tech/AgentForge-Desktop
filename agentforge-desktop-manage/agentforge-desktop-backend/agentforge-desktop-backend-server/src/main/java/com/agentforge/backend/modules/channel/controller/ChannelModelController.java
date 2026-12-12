package com.agentforge.backend.modules.channel.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.domain.pojo.*;
import com.agentforge.backend.modules.channel.domain.req.*;
import com.agentforge.backend.modules.channel.domain.vo.*;
import com.agentforge.backend.modules.channel.service.*;

import org.springframework.web.bind.annotation.*;

import java.util.List;

import javax.servlet.http.*;

@RestController
public class ChannelModelController {
    private final IChannelModelService service;

    public ChannelModelController(IChannelModelService service) {
        this.service = service;
    }

    @GetMapping("/admin/api/channel-model/list")
    public ResponseResult<PageResult<List<ChannelModelVo>>> list(ChannelModelPageQueryReq req) {
        return ResponseResult.success(service.page(req));
    }

    @PostMapping("/admin/api/channel-model/upsert")
    public ResponseResult<ChannelModelVo> save(@RequestBody ChannelModelUpsertReq req) {
        return ResponseResult.success(service.save(req));
    }

    @DeleteMapping("/admin/api/channel-model/{id}")
    public ResponseResult<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseResult.success();
    }
}
