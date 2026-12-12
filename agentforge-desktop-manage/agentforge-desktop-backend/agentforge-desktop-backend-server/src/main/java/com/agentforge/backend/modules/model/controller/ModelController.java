package com.agentforge.backend.modules.model.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.model.domain.req.ModelCopyReq;
import com.agentforge.backend.modules.model.domain.req.ModelPageQueryReq;
import com.agentforge.backend.modules.model.domain.req.ModelUpsertReq;
import com.agentforge.backend.modules.model.domain.vo.ModelCopyVo;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionListVo;
import com.agentforge.backend.modules.model.domain.vo.ModelVo;
import com.agentforge.backend.modules.model.service.IModelService;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import javax.annotation.Resource;

/** 内置模型管理接口及桌面端模型投影入口。 */
@RestController
public class ModelController {
    @Resource
    private IModelService modelService;

    @GetMapping("/admin/api/model/list")
    public ResponseResult<PageResult<List<ModelVo>>> list(ModelPageQueryReq req) {
        return ResponseResult.success(modelService.page(req));
    }

    @PostMapping("/admin/api/model/upsert")
    public ResponseResult<ModelVo> save(@RequestBody ModelUpsertReq req) {
        return ResponseResult.success(modelService.save(req));
    }

    @PostMapping("/admin/api/model/{id}/copy")
    public ResponseResult<ModelCopyVo> copy(@PathVariable Long id, @RequestBody ModelCopyReq req) {
        return ResponseResult.success(modelService.copyModel(id, req));
    }

    @DeleteMapping("/admin/api/model/{id}")
    public ResponseResult<Void> delete(@PathVariable Long id) {
        modelService.delete(id);
        return ResponseResult.success();
    }

    @GetMapping("/open/v1/desktop/models")
    public ResponseResult<ModelProjectionListVo> projections() {
        return ResponseResult.success(modelService.projections());
    }
}
