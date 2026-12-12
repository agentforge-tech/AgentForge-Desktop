package com.agentforge.backend.modules.gateway.controller;

import com.agentforge.backend.modules.gateway.domain.req.ChatCompletionReq;
import com.agentforge.backend.modules.gateway.domain.vo.ModelItemVo;
import com.agentforge.backend.modules.gateway.domain.vo.ModelListVo;
import com.agentforge.backend.modules.gateway.service.GatewayService;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionVo;
import com.agentforge.backend.modules.model.service.IModelService;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.*;

import java.io.IOException;

/**
 * OpenAI 兼容网关：对外严格遵循 OpenAI 协议，不额外包平台响应体。
 */
@RestController
@RequestMapping("/v1")
public class GatewayController {
    private final GatewayService g;
    private final IModelService service;
    private final ObjectMapper json;

    public GatewayController(GatewayService g, IModelService service, ObjectMapper json) {
        this.g = g;
        this.service = service;
        this.json = json;
    }

    @GetMapping("/models")
    public ModelListVo models() {
        ModelListVo list = new ModelListVo();
        for (ModelProjectionVo m : service.projections().getModels()) {
            ModelItemVo item = new ModelItemVo();
            item.setId(m.getCode());
            list.getData().add(item);
        }
        return list;
    }

    @PostMapping("/chat/completions")
    public void chat(
            @RequestBody ChatCompletionReq req, HttpServletRequest r, HttpServletResponse s)
            throws IOException {
        g.chat((Long) r.getAttribute("platform.keyUser"), req.toObjectNode(json), s);
    }
}
