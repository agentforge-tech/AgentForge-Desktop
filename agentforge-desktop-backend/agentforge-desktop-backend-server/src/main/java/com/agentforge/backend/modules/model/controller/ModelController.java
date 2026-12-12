package com.agentforge.backend.modules.model.controller;

import org.springframework.web.bind.annotation.*;
import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.domain.common.pager.PageResult;

import java.util.List;
import javax.servlet.http.*;

import com.agentforge.backend.modules.model.service.*;
import com.agentforge.backend.modules.model.domain.req.*;
import com.agentforge.backend.modules.model.domain.vo.*;
import com.agentforge.backend.modules.model.domain.pojo.*;

@RestController
public class ModelController {
    private final IModelService service;

    public ModelController(IModelService service) {
        this.service = service;
    }

    @GetMapping("/admin/api/model/list")
    public ResponseResult<PageResult<List<ModelVo>>> list(ModelPageQueryReq req) {
        return ResponseResult.success(service.page(req));
    }

    @PostMapping("/admin/api/model/upsert")
    public ResponseResult<ModelVo> save(@RequestBody ModelUpsertReq req) {
        return ResponseResult.success(service.save(req));
    }

    @DeleteMapping("/admin/api/model/{id}")
    public ResponseResult<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseResult.success();
    }

    @GetMapping("/open/v1/desktop/models")
    public ResponseResult<ModelProjectionListVo> projections() {
        return ResponseResult.success(service.projections());
    }
}