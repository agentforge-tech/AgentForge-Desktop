package com.agentforge.backend.modules.group.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.group.domain.req.GroupPageQueryReq;
import com.agentforge.backend.modules.group.domain.req.GroupUpsertReq;
import com.agentforge.backend.modules.group.domain.vo.GroupVo;
import com.agentforge.backend.modules.group.service.IGroupService;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import javax.annotation.Resource;

/** 分组管理接口：维护路由策略与状态。 */
@RestController
public class GroupController {
    @Resource
    private IGroupService groupService;

    @GetMapping("/admin/api/group/list")
    public ResponseResult<PageResult<List<GroupVo>>> list(GroupPageQueryReq req) {
        return ResponseResult.success(groupService.page(req));
    }

    @PostMapping("/admin/api/group/upsert")
    public ResponseResult<GroupVo> save(@RequestBody GroupUpsertReq req) {
        return ResponseResult.success(groupService.save(req));
    }

    @DeleteMapping("/admin/api/group/{id}")
    public ResponseResult<Void> delete(@PathVariable Long id) {
        groupService.delete(id);
        return ResponseResult.success();
    }
}
