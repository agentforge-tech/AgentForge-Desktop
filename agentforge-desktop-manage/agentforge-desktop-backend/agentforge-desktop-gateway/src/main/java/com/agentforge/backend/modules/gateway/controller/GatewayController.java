package com.agentforge.backend.modules.gateway.controller;

import com.agentforge.backend.modules.gateway.domain.req.ChatCompletionReq;
import com.agentforge.backend.modules.gateway.domain.vo.ModelItemVo;
import com.agentforge.backend.modules.gateway.domain.vo.ModelListVo;
import com.agentforge.backend.modules.gateway.service.GatewayService;
import com.agentforge.backend.modules.gateway.service.IGatewayModelService;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * OpenAI 兼容网关：对外严格遵循 OpenAI 协议，不额外包平台响应体。
 */
@RestController
@RequestMapping("/v1")
public class GatewayController {
    @Resource
    private GatewayService gatewayService;

    @Resource
    private IGatewayModelService modelService;

    @Resource
    private ObjectMapper json;

    /** 返回 OpenAI 标准模型列表，仅包含平台当前可用模型。 */
    @GetMapping("/models")
    public ModelListVo models() {
        ModelListVo list = new ModelListVo();
        for (String modelCode : modelService.availableModelCodes()) {
            ModelItemVo item = new ModelItemVo();
            item.setId(modelCode);
            list.getData().add(item);
        }
        return list;
    }

    /** 用户 ID 已由网关鉴权写入请求，响应由网关按 JSON 或 SSE 协议直接输出。 */
    @PostMapping("/chat/completions")
    public void chat(
            @RequestBody ChatCompletionReq req, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        gatewayService.chat(
                (Long) request.getAttribute("platform.keyUser"),
                req.toObjectNode(json),
                request,
                response);
    }
}
