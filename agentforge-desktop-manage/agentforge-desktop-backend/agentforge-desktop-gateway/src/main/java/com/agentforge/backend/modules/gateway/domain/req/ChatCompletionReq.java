package com.agentforge.backend.modules.gateway.domain.req;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OpenAI 兼容的 Chat Completions 入参。
 *
 * <p>只显式约束网关自身会用到的字段；其余标准/扩展字段通过 {@link JsonAnySetter} 原样保留，
 * 转发上游时不会有损。
 */
@Schema(description = "OpenAI Chat Completions 请求")
public class ChatCompletionReq {

    @Schema(description = "对外模型编码")
    private String model;

    @Schema(description = "对话消息，遵循 OpenAI messages 结构")
    private JsonNode messages;

    @Schema(description = "是否流式返回")
    private Boolean stream;

    @JsonProperty("max_tokens")
    private Integer maxTokens;

    @JsonProperty("max_completion_tokens")
    private Integer maxCompletionTokens;

    @JsonProperty("stream_options")
    private JsonNode streamOptions;

    private JsonNode tools;

    @JsonProperty("tool_choice")
    private JsonNode toolChoice;

    private final Map<String, JsonNode> extra = new LinkedHashMap<>();

    @JsonAnySetter
    public void putExtra(String name, JsonNode value) {
        extra.put(name, value);
    }

    /** 还原为上游可直接转发的 JSON 结构，未建模字段一并不丢失。 */
    public ObjectNode toObjectNode(ObjectMapper mapper) {
        ObjectNode node = mapper.createObjectNode();
        extra.forEach(node::set);
        if (model != null) node.put("model", model);
        if (messages != null) node.set("messages", messages);
        if (stream != null) node.put("stream", stream);
        if (maxTokens != null) node.put("max_tokens", maxTokens);
        if (maxCompletionTokens != null) node.put("max_completion_tokens", maxCompletionTokens);
        if (streamOptions != null) node.set("stream_options", streamOptions);
        if (tools != null) node.set("tools", tools);
        if (toolChoice != null) node.set("tool_choice", toolChoice);
        return node;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public JsonNode getMessages() {
        return messages;
    }

    public void setMessages(JsonNode messages) {
        this.messages = messages;
    }

    public Boolean getStream() {
        return stream;
    }

    public void setStream(Boolean stream) {
        this.stream = stream;
    }

    public Integer getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(Integer maxTokens) {
        this.maxTokens = maxTokens;
    }

    public Integer getMaxCompletionTokens() {
        return maxCompletionTokens;
    }

    public void setMaxCompletionTokens(Integer maxCompletionTokens) {
        this.maxCompletionTokens = maxCompletionTokens;
    }

    public JsonNode getStreamOptions() {
        return streamOptions;
    }

    public void setStreamOptions(JsonNode streamOptions) {
        this.streamOptions = streamOptions;
    }

    public JsonNode getTools() {
        return tools;
    }

    public void setTools(JsonNode tools) {
        this.tools = tools;
    }

    public JsonNode getToolChoice() {
        return toolChoice;
    }

    public void setToolChoice(JsonNode toolChoice) {
        this.toolChoice = toolChoice;
    }
}
