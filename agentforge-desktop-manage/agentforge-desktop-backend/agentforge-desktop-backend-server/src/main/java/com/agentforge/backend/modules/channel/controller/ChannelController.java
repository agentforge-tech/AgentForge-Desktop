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
public class ChannelController {
    private final IChannelService service;

    public ChannelController(IChannelService service) {
        this.service = service;
    }

    @GetMapping("/admin/api/channel/list")
    public ResponseResult<PageResult<List<ChannelVo>>> list(ChannelPageQueryReq req) {
        return ResponseResult.success(service.page(req));
    }

    @PostMapping("/admin/api/channel/upsert")
    public ResponseResult<ChannelVo> save(@RequestBody ChannelUpsertReq req) {
        return ResponseResult.success(service.save(req));
    }

    @DeleteMapping("/admin/api/channel/{id}")
    public ResponseResult<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseResult.success();
    }
}
