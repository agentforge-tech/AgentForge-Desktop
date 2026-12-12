package com.agentforge.backend.modules.gateway.service;

import static com.agentforge.backend.common.platform.Values.*;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.common.platform.Secrets;
import com.agentforge.backend.modules.channel.domain.dto.ChannelRouteDto;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelTestVo;
import com.agentforge.backend.modules.channel.service.IChannelService;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;
import com.agentforge.backend.modules.group.service.IGroupService;
import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;
import com.agentforge.backend.modules.model.service.IModelService;
import com.agentforge.backend.modules.usage.domain.pojo.UsageLogPojo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import javax.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class GatewayService {
    private final IGroupService groups;
    private final IChannelService channels;
    private final IModelService models;
    private final Secrets secrets;
    private final BillingService billing;
    private final ObjectMapper json;
    private final Map<Long, AtomicLong> cursors = new ConcurrentHashMap<Long, AtomicLong>();

    private static final ScheduledExecutorService DEADLINES =
            Executors.newSingleThreadScheduledExecutor(
                    new java.util.concurrent.ThreadFactory() {
                        @Override
                        public Thread newThread(Runnable r) {
                            Thread t = new Thread(r, "upstream-deadline");
                            t.setDaemon(true);
                            return t;
                        }
                    });

    public GatewayService(
            IGroupService groups,
            IChannelService channels,
            IModelService models,
            Secrets secrets,
            BillingService billing,
            ObjectMapper json) {
        this.groups = groups;
        this.channels = channels;
        this.models = models;
        this.secrets = secrets;
        this.billing = billing;
        this.json = json;
    }

    /** 上游响应：状态码 + 响应体流。 */
    private static final class Upstream {
        final int status;
        final InputStream body;

        Upstream(int status, InputStream body) {
            this.status = status;
            this.body = body;
        }
    }

    private Upstream post(
            String url, Map<String, String> headers, String body, long timeoutMs)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(
                (int) Math.max(1000, Math.min(Integer.MAX_VALUE, timeoutMs)));
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Accept", "application/json, text/event-stream");
        for (Map.Entry<String, String> h : headers.entrySet()) {
            conn.setRequestProperty(h.getKey(), h.getValue());
        }
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(payload.length);
        OutputStream out = conn.getOutputStream();
        try {
            out.write(payload);
            out.flush();
        } finally {
            out.close();
        }
        int status = conn.getResponseCode();
        InputStream in = null;
        try {
            in = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
        } catch (IOException e) {
            in = null;
        }
        return new Upstream(
                status, in == null ? new ByteArrayInputStream(new byte[0]) : in);
    }

    private int probe(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        for (Map.Entry<String, String> h : headers.entrySet()) {
            conn.setRequestProperty(h.getKey(), h.getValue());
        }
        int status = conn.getResponseCode();
        InputStream in = null;
        try {
            in = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
            if (in != null) {
                byte[] buffer = new byte[4096];
                while (in.read(buffer) != -1) {
                    // 仅消费响应体
                }
            }
        } catch (IOException ignored) {
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
            conn.disconnect();
        }
        return status;
    }

    public void chat(long user, ObjectNode req, HttpServletResponse response)
            throws IOException {
        if (!req.path("messages").isArray()
                || req.path("messages").isEmpty()
                || !req.path("model").isTextual()) {
            throw PlatformException.bad("model 与 messages 必填");
        }
        String code = req.path("model").asText();
        ModelPojo m = models.findActive(code);
        GroupPojo g = groups.get(m.getGroupId());
        List<ChannelRouteDto> routes = models.routes(m);
        if (routes.isEmpty()) {
            throw new PlatformException(503, "NO_AVAILABLE_CHANNEL", "暂无可用渠道");
        }
        routes.sort(new Comparator<ChannelRouteDto>() {
            @Override
            public int compare(ChannelRouteDto a, ChannelRouteDto b) {
                return Long.compare(num(a.getPriority()), num(b.getPriority()));
            }
        });
        final long group = num(g.getId());
        ChannelRouteDto c =
                routes.get(
                        num(g.getStrategy()) == 1
                                ? 0
                                : (int)
                                        Math.floorMod(
                                                cursors
                                                        .computeIfAbsent(
                                                                group,
                                                                new java.util.function
                                                                                .Function<Long,
                                                                                AtomicLong>() {
                                                                            @Override
                                                                            public AtomicLong
                                                                                    apply(
                                                                                            Long
                                                                                                    k) {
                                                                                return new AtomicLong();
                                                                            }
                                                                        })
                                                        .getAndIncrement(),
                                                routes.size()));
        boolean stream = req.path("stream").asBoolean(false);
        long start = System.currentTimeMillis();
        int input =
                Math.max(
                        1,
                        (req.path("messages").toString().length()
                                        + req.path("tools").toString().length()
                                        + 3)
                                / 4);
        long max = req.path("max_completion_tokens").asLong(req.path("max_tokens").asLong(4096));
        if (max < 1 || max > 1000000) {
            throw PlatformException.bad("最大输出 token 无效");
        }
        BillingService.Reservation reserve =
                billing.reserve(user, billing.credits(input + max, m), yes(m.getFree()));
        boolean settled = false;
        String requestId = UUID.randomUUID().toString();
        response.setHeader("X-Request-Id", requestId);
        try {
            ObjectNode upstream = req.deepCopy();
            upstream.put("model", c.getUpstreamModelName());
            boolean anthropic = "ANTHROPIC".equals(c.getProtocol());
            if (stream && !anthropic) {
                ObjectNode options = upstream.with("stream_options");
                options.put("include_usage", true);
            }
            if (anthropic) {
                upstream = anthropicRequest(upstream, (int) max);
            }
            String root = c.getBaseUrl().replaceAll("/+$", "");
            String path = anthropic ? "/messages" : "/chat/completions";
            if (!root.endsWith("/v1")) {
                root += "/v1";
            }
            Map<String, String> headers = new LinkedHashMap<String, String>();
            String key = secrets.decrypt(c.getApiKeyCipher());
            if (anthropic) {
                headers.put("x-api-key", key);
                headers.put("anthropic-version", "2023-06-01");
            } else {
                headers.put("Authorization", "Bearer " + key);
            }
            Upstream upstreamResponse =
                    post(root + path, headers, upstream.toString(), num(c.getTimeoutMs()));
            try {
                ScheduledFuture<?> deadline =
                        DEADLINES.schedule(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        try {
                                            upstreamResponse.body.close();
                                        } catch (IOException ignored) {
                                        }
                                    }
                                },
                                Math.max(
                                        1,
                                        num(c.getTimeoutMs())
                                                - (System.currentTimeMillis() - start)),
                                TimeUnit.MILLISECONDS);
                try {
                    if (upstreamResponse.status < 200 || upstreamResponse.status >= 300) {
                        throw new PlatformException(
                                502,
                                "UPSTREAM_ERROR",
                                "上游请求失败（" + upstreamResponse.status + "）");
                    }
                    Map<String, Object> usage;
                    int output = 0;
                    ObjectNode result = null;
                    if (!stream) {
                        JsonNode parsed = json.readTree(upstreamResponse.body);
                        if (parsed == null || !parsed.isObject() || parsed.has("error")) {
                            throw new IOException("Invalid upstream response");
                        }
                        result = (ObjectNode) parsed;
                        if (anthropic) {
                            usage = asMap(result.get("usage"));
                            result = anthropicResponse(result, code, requestId);
                        } else {
                            if (!result.path("choices").isArray()
                                    || result.path("choices").isEmpty()) {
                                throw new IOException("Missing choices");
                            }
                            usage = asMap(result.get("usage"));
                            result.put("model", code);
                        }
                        output =
                                (int)
                                        Math.min(
                                                Integer.MAX_VALUE,
                                                (outputChars(result) + 3) / 4);
                    } else {
                        response.setContentType("text/event-stream;charset=UTF-8");
                        response.setHeader("Cache-Control", "no-cache");
                        response.setHeader("X-Accel-Buffering", "no");
                        StreamResult sr = stream(upstreamResponse.body, response, anthropic, code, requestId);
                        usage = sr.usage;
                        output = sr.output;
                    }
                    UsageLogPojo log = billing.metering(m, usage, input, output);
                    log.setIsFree(Objects.equals(m.getFree(), 1) ? 1 : 0);
                    log.setRequestId(requestId);
                    log.setUserId(user);
                    log.setModelId(m.getId());
                    log.setGroupId(group);
                    log.setChannelId(c.getId());
                    log.setModelCode(code);
                    log.setStatus("SUCCESS");
                    log.setLatencyMs(Math.toIntExact(System.currentTimeMillis() - start));
                    log.setHttpStatus(upstreamResponse.status);
                    log.setStream(stream ? 1 : 0);
                    billing.settle(reserve, log);
                    settled = true;
                    if (stream) {
                        if (anthropic
                                && req.path("stream_options").path("include_usage").asBoolean()) {
                            ObjectNode meter = chunk(code, requestId, json.createObjectNode(), null);
                            meter.set("choices", json.createArrayNode());
                            ObjectNode normalized =
                                    json.createObjectNode()
                                            .put("prompt_tokens", num(log.getInputTokens()))
                                            .put("completion_tokens", num(log.getOutputTokens()))
                                            .put("total_tokens", num(log.getTotalTokens()));
                            normalized.set(
                                    "prompt_tokens_details",
                                    json.createObjectNode()
                                            .put("cached_tokens", num(log.getCachedTokens())));
                            meter.set("usage", normalized);
                            response.getOutputStream()
                                    .write(
                                            ("data: " + meter + "\n\n")
                                                    .getBytes(StandardCharsets.UTF_8));
                        }
                        response.getOutputStream()
                                .write("data: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
                        response.flushBuffer();
                    } else {
                        response.setContentType("application/json;charset=UTF-8");
                        json.writeValue(response.getOutputStream(), result);
                    }
                } finally {
                    deadline.cancel(false);
                }
            } finally {
                try {
                    upstreamResponse.body.close();
                } catch (IOException ignored) {
                }
            }
        } catch (PlatformException e) {
            throw e;
        } catch (Exception e) {
            if (response.isCommitted()) {
                try {
                    response.getOutputStream()
                            .write(
                                    "data: {\"error\":{\"code\":\"UPSTREAM_ERROR\",\"message\":\"请求未完整完成\"}}\n\n"
                                            .getBytes(StandardCharsets.UTF_8));
                    response.flushBuffer();
                } catch (IOException ignored) {
                }
                return;
            }
            throw new PlatformException(502, "UPSTREAM_ERROR", "上游请求未完整完成");
        } finally {
            if (!settled) {
                billing.refund(reserve);
            }
        }
    }

    private long outputChars(JsonNode node) {
        long count = 0;
        for (JsonNode choice : node.path("choices")) {
            JsonNode msg = choice.has("delta") ? choice.path("delta") : choice.path("message");
            for (String field : Arrays.asList("content", "reasoning_content", "reasoning")) {
                count += msg.path(field).asText("").length();
            }
            for (JsonNode tool : msg.path("tool_calls")) {
                count += tool.path("function").path("arguments").asText("").length();
            }
        }
        return count;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(JsonNode n) {
        return n == null || !n.isObject()
                ? null
                : (Map<String, Object>) json.convertValue(n, Map.class);
    }

    /** 流式转发结果：usage + 输出 token 估算。 */
    private static final class StreamResult {
        final Map<String, Object> usage;
        final int output;

        StreamResult(Map<String, Object> usage, int output) {
            this.usage = usage;
            this.output = output;
        }
    }

    private StreamResult stream(
            InputStream body,
            HttpServletResponse response,
            boolean anthropic,
            String code,
            String id)
            throws IOException, UnsupportedEncodingException {
        BufferedReader reader =
                new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
        Map<String, Object> usage = null;
        String line;
        boolean done = false;
        long chars = 0;
        int toolIndex = -1;
        while ((line = reader.readLine()) != null) {
            if (!line.startsWith("data:")) {
                continue;
            }
            String data = line.substring(5).trim();
            if (data.isEmpty()) {
                continue;
            }
            if (data.equals("[DONE]")) {
                done = true;
                break;
            }
            JsonNode node = json.readTree(data);
            if (node.has("error") || node.path("type").asText().equals("error")) {
                throw new IOException("Stream error");
            }
            ObjectNode outgoing;
            if (!anthropic) {
                if (node.has("usage") && !node.get("usage").isNull()) {
                    usage = asMap(node.get("usage"));
                }
                outgoing = (ObjectNode) node;
                outgoing.put("model", code);
                chars += outputChars(node);
            } else {
                String type = node.path("type").asText();
                ObjectNode delta = json.createObjectNode();
                String finish = null;
                if ("message_start".equals(type)) {
                    usage = asMap(node.path("message").get("usage"));
                    delta.put("role", "assistant");
                } else if ("content_block_start".equals(type)) {
                    JsonNode block = node.path("content_block");
                    if (block.path("type").asText().equals("tool_use")) {
                        toolIndex++;
                        ObjectNode tool = json.createObjectNode();
                        tool.put("index", toolIndex);
                        tool.put("id", block.path("id").asText());
                        tool.put("type", "function");
                        tool.set(
                                "function",
                                json.createObjectNode()
                                        .put("name", block.path("name").asText())
                                        .put("arguments", ""));
                        delta.set("tool_calls", json.createArrayNode().add(tool));
                    } else if (block.has("text")) {
                        delta.put("content", block.path("text").asText());
                        chars += block.path("text").asText().length();
                    }
                } else if ("content_block_delta".equals(type)) {
                    JsonNode d = node.path("delta");
                    if (d.has("text")) {
                        delta.put("content", d.path("text").asText());
                        chars += d.path("text").asText().length();
                    } else if (d.has("partial_json")) {
                        ObjectNode call = json.createObjectNode();
                        call.put("index", toolIndex);
                        call.set(
                                "function",
                                json.createObjectNode()
                                        .put("arguments", d.path("partial_json").asText()));
                        delta.set("tool_calls", json.createArrayNode().add(call));
                        chars += d.path("partial_json").asText().length();
                    } else if (d.has("thinking")) {
                        delta.put("reasoning_content", d.path("thinking").asText());
                        chars += d.path("thinking").asText().length();
                    }
                } else if ("message_delta".equals(type)) {
                    if (node.has("usage")) {
                        if (usage == null) {
                            usage = new LinkedHashMap<String, Object>();
                        }
                        usage.putAll(asMap(node.get("usage")));
                    }
                    finish = finish(node.path("delta").path("stop_reason").asText());
                } else if ("message_stop".equals(type)) {
                    done = true;
                } else {
                    continue;
                }
                outgoing = chunk(code, id, delta, finish);
            }
            response.getOutputStream()
                    .write(("data: " + outgoing + "\n\n").getBytes(StandardCharsets.UTF_8));
            response.flushBuffer();
            if (done) {
                break;
            }
        }
        if (!done) {
            throw new IOException("Incomplete stream");
        }
        return new StreamResult(usage, (int) Math.min(Integer.MAX_VALUE, (chars + 3) / 4));
    }

    private String finish(String reason) {
        if ("tool_use".equals(reason)) {
            return "tool_calls";
        }
        if ("max_tokens".equals(reason)) {
            return "length";
        }
        return "stop";
    }

    private ObjectNode chunk(String code, String id, ObjectNode delta, String finish) {
        ObjectNode n =
                json.createObjectNode()
                        .put("id", "chatcmpl-" + id)
                        .put("object", "chat.completion.chunk")
                        .put("created", System.currentTimeMillis() / 1000)
                        .put("model", code);
        ObjectNode choice = json.createObjectNode().put("index", 0);
        choice.set("delta", delta);
        if (finish == null) {
            choice.putNull("finish_reason");
        } else {
            choice.put("finish_reason", finish);
        }
        n.set("choices", json.createArrayNode().add(choice));
        return n;
    }

    private ObjectNode anthropicRequest(ObjectNode req, int max) {
        ObjectNode out = json.createObjectNode();
        out.put("model", req.path("model").asText());
        out.put("max_tokens", max);
        out.put("stream", req.path("stream").asBoolean());
        for (String k : Arrays.asList("temperature", "top_p")) {
            if (req.has(k)) {
                out.set(k, req.get(k));
            }
        }
        if (req.has("stop")) {
            out.set(
                    "stop_sequences",
                    req.get("stop").isArray()
                            ? req.get("stop")
                            : json.createArrayNode().add(req.get("stop")));
        }
        ArrayNode messages = json.createArrayNode(), system = json.createArrayNode();
        for (JsonNode m : req.path("messages")) {
            String role = m.path("role").asText();
            if (role.equals("system") || role.equals("developer")) {
                system.add(
                        json.createObjectNode()
                                .put("type", "text")
                                .put("text", m.path("content").asText()));
                continue;
            }
            ArrayNode content = json.createArrayNode();
            JsonNode raw = m.get("content");
            if (role.equals("tool")) {
                content.add(
                        json.createObjectNode()
                                .put("type", "tool_result")
                                .put("tool_use_id", m.path("tool_call_id").asText())
                                .put(
                                        "content",
                                        raw == null
                                                ? ""
                                                : raw.isTextual() ? raw.asText() : raw.toString()));
                role = "user";
            } else {
                if (raw != null && raw.isTextual() && !raw.asText().isEmpty()) {
                    content.add(
                            json.createObjectNode()
                                    .put("type", "text")
                                    .put("text", raw.asText()));
                } else if (raw != null && raw.isArray()) {
                    for (JsonNode part : raw) {
                        if (part.path("type").asText().equals("text")) {
                            content.add(part);
                        } else if (part.path("type").asText().equals("image_url")) {
                            String url = part.path("image_url").path("url").asText();
                            ObjectNode source = json.createObjectNode();
                            if (url.startsWith("data:")) {
                                int sep = url.indexOf(";base64,");
                                if (sep < 0) {
                                    throw PlatformException.bad("图片格式无效");
                                }
                                source.put("type", "base64")
                                        .put("media_type", url.substring(5, sep))
                                        .put("data", url.substring(sep + 8));
                            } else {
                                source.put("type", "url").put("url", url);
                            }
                            content.add(
                                    json.createObjectNode()
                                            .put("type", "image")
                                            .set("source", source));
                        } else {
                            throw PlatformException.bad("该渠道不支持此内容类型");
                        }
                    }
                }
                for (JsonNode tool : m.path("tool_calls")) {
                    ObjectNode b =
                            json.createObjectNode()
                                    .put("type", "tool_use")
                                    .put("id", tool.path("id").asText())
                                    .put("name", tool.path("function").path("name").asText());
                    try {
                        b.set(
                                "input",
                                json.readTree(
                                        tool.path("function").path("arguments").asText("{}")));
                    } catch (Exception e) {
                        throw PlatformException.bad("工具参数 JSON 无效");
                    }
                    content.add(b);
                }
            }
            messages.add(json.createObjectNode().put("role", role).set("content", content));
        }
        out.set("messages", messages);
        if (!system.isEmpty()) {
            out.set("system", system);
        }
        if (req.has("tools")) {
            ArrayNode tools = json.createArrayNode();
            for (JsonNode t : req.path("tools")) {
                JsonNode f = t.path("function");
                ObjectNode tool =
                        json.createObjectNode()
                                .put("name", f.path("name").asText())
                                .put("description", f.path("description").asText());
                tool.set(
                        "input_schema",
                        f.has("parameters")
                                ? f.get("parameters")
                                : json.createObjectNode().put("type", "object"));
                tools.add(tool);
            }
            out.set("tools", tools);
        }
        if (req.has("tool_choice")) {
            JsonNode t = req.get("tool_choice");
            String v = t.asText();
            ObjectNode choice = json.createObjectNode();
            if (t.isObject()) {
                choice.put("type", "tool").put("name", t.path("function").path("name").asText());
            } else {
                choice.put(
                        "type",
                        v.equals("required") ? "any" : v.equals("none") ? "none" : "auto");
            }
            out.set("tool_choice", choice);
        }
        return out;
    }

    private ObjectNode anthropicResponse(ObjectNode raw, String code, String id) {
        ObjectNode msg = json.createObjectNode().put("role", "assistant");
        StringBuilder content = new StringBuilder();
        ArrayNode calls = json.createArrayNode();
        for (JsonNode b : raw.path("content")) {
            if (b.path("type").asText().equals("text")) {
                content.append(b.path("text").asText());
            } else if (b.path("type").asText().equals("tool_use")) {
                ObjectNode call =
                        json.createObjectNode()
                                .put("id", b.path("id").asText())
                                .put("type", "function");
                call.set(
                        "function",
                        json.createObjectNode()
                                .put("name", b.path("name").asText())
                                .put("arguments", b.path("input").toString()));
                calls.add(call);
            }
        }
        msg.put("content", content.toString());
        if (!calls.isEmpty()) {
            msg.set("tool_calls", calls);
        }
        ObjectNode result =
                chunk(code, id, json.createObjectNode(), finish(raw.path("stop_reason").asText()));
        result.put("object", "chat.completion");
        ObjectNode choice = (ObjectNode) result.path("choices").get(0);
        choice.remove("delta");
        choice.set("message", msg);
        JsonNode u = raw.path("usage");
        long in =
                u.path("input_tokens").asLong()
                        + u.path("cache_read_input_tokens").asLong()
                        + u.path("cache_creation_input_tokens").asLong();
        long out = u.path("output_tokens").asLong();
        result.set(
                "usage",
                json.createObjectNode()
                        .put("prompt_tokens", in)
                        .put("completion_tokens", out)
                        .put("total_tokens", in + out));
        return result;
    }

    public ChannelTestVo test(long channelId) {
        ChannelPojo c = channels.get(channelId);
        String root = c.getBaseUrl().replaceAll("/+$", "");
        if (!root.endsWith("/v1")) {
            root += "/v1";
        }
        try {
            Map<String, String> headers = new LinkedHashMap<String, String>();
            String k = secrets.decrypt(c.getApiKeyCipher());
            if ("ANTHROPIC".equals(c.getProtocol())) {
                headers.put("x-api-key", k);
                headers.put("anthropic-version", "2023-06-01");
            } else {
                headers.put("Authorization", "Bearer " + k);
            }
            int status = probe(root + "/models", headers);
            ChannelTestVo vo = new ChannelTestVo();
            vo.setSuccess(status >= 200 && status < 300);
            vo.setHttpStatus(status);
            return vo;
        } catch (Exception e) {
            ChannelTestVo vo = new ChannelTestVo();
            vo.setSuccess(false);
            vo.setMessage("渠道连接失败");
            return vo;
        }
    }
}
