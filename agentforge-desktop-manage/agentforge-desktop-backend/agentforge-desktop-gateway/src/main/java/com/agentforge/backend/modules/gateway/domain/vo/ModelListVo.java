package com.agentforge.backend.modules.gateway.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

@Schema(description = "OpenAI 模型列表响应")
public class ModelListVo {

    private String object = "list";

    private List<ModelItemVo> data = new ArrayList<>();

    public String getObject() {
        return object;
    }

    public void setObject(String object) {
        this.object = object;
    }

    public List<ModelItemVo> getData() {
        return data;
    }

    public void setData(List<ModelItemVo> data) {
        this.data = data;
    }
}
