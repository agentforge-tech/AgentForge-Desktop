package com.agentforge.backend.modules.gateway.service;

import static com.agentforge.backend.common.platform.Values.num;
import static com.agentforge.backend.common.platform.Values.yes;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayGroupDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayReservation;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayUsageDto;
import com.agentforge.backend.modules.gateway.util.AnthropicCodecUtil;
import com.agentforge.backend.modules.gateway.util.TokenUtil;
import com.agentforge.backend.modules.gateway.util.UpstreamUtil;
import com.agentforge.backend.utils.HttpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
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
import java.util.concurrent.atomic.AtomicLong;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletResponse;

/**
 * 模型网关：OpenAI 兼容对话协议入口与上游转发。
 * 主流程只负责编排（选道 → 预扣 → 上游调用 → 计量结算 → 回写），
 * 协议转换、寻址鉴权、token 口径等工具逻辑收敛在 gateway.util 与 HttpUtil 中。
 *
 * @author changlu
 */
@Service
public class GatewayService {
    private static final Logger LOGGER = LoggerFactory.getLogger(GatewayService.class);
    @Autowired
    private IGatewayModelService modelService;

    @Autowired
    private IGatewayBillingService billingService;

    @Resource
    private ObjectMapper json;

    /** 分组轮询游标：groupId → 请求计数（策略非"固定优先级"时按取模轮询选道） */
    private final Map<Long, AtomicLong> cursors = new ConcurrentHashMap<Long, AtomicLong>();

    /** 流式读超时守护线程：剩余预算耗尽时强制关闭上游流，避免连接悬挂 */
    private static final ScheduledExecutorService DEADLINES =
            Executors.newSingleThreadScheduledExecutor(
                    r -> {
                        Thread t = new Thread(r, "upstream-deadline");
                        t.setDaemon(true);
                        return t;
                    });

    /** 流式转发结果：上游 usage + 输出 token 估算。 */
    private static final class StreamResult {
        final Map<String, Object> usage;
        final int output;

        StreamResult(Map<String, Object> usage, int output) {
            this.usage = usage;
            this.output = output;
        }
    }

    /**
     * OpenAI 兼容对话主流程：
     * 参数校验 → 路由选道 → token 估算与积分预扣 → 上游调用（双协议）→ 计量结算 → 响应回写。
     * 流式/非流式均支持；Anthropic 渠道由 {@link AnthropicCodecUtil} 做协议双向转换。
     */
    public void chat(long userId, ObjectNode req, HttpServletResponse response) throws IOException {
        // 1. 入参校验：model 必填 + messages 非空数组
        if (!req.path("messages").isArray()
                || req.path("messages").isEmpty()
                || !req.path("model").isTextual()) {
            throw PlatformException.bad("model 与 messages 必填");
        }
        String code = req.path("model").asText();
        JsonNode requestedGroup = req.get("group_id");
        if (requestedGroup != null
                && (!requestedGroup.isIntegralNumber()
                        || !requestedGroup.canConvertToLong()
                        || requestedGroup.longValue() <= 0)) {
            throw PlatformException.bad("group_id 必须为正整数");
        }

        // 2. 模型 → 分组 → 候选路由，按优先级升序排列
        GatewayModelDto model = modelService.findActive(code);
        if (requestedGroup != null && !Objects.equals(model.getGroupId(), requestedGroup.longValue())) {
            throw PlatformException.bad("模型编码与 group_id 不匹配");
        }
        GatewayGroupDto groupConfig = modelService.group(model.getGroupId());
        List<GatewayChannelDto> routes = modelService.routes(model);
        if (routes.isEmpty()) {
            throw new PlatformException(503, "NO_AVAILABLE_CHANNEL", "暂无可用渠道");
        }
        routes.sort((a, b) -> Long.compare(num(a.getPriority()), num(b.getPriority())));

        // 3. 按分组策略选道（固定优先级 / 轮询）
        final long groupId = num(groupConfig.getId());
        GatewayChannelDto channel = pick(routes, groupId, num(groupConfig.getStrategy()));

        // 4. 输入 token 粗估（~4 字符/token）+ 输出上限校验，随后按"输入+最大输出"预扣积分
        boolean stream = req.path("stream").asBoolean(false);
        long start = System.currentTimeMillis();
        int input =
                Math.max(
                        1,
                        TokenUtil.estimate(
                                (long) req.path("messages").toString().length()
                                        + req.path("tools").toString().length()));
        long max = req.path("max_completion_tokens").asLong(req.path("max_tokens").asLong(4096));
        if (max < 1 || max > 1000000) {
            throw PlatformException.bad("最大输出 token 无效");
        }
        GatewayReservation reserve =
                billingService.reserve(userId, billingService.credits(input + max, model), yes(model.getFree()));
        boolean settled = false;
        String requestId = UUID.randomUUID().toString();
        response.setHeader("X-Request-Id", requestId);

        try {
            // 5. 组装上游请求体：替换为渠道侧模型名；Anthropic 渠道做请求协议转换
            ObjectNode upstream = req.deepCopy();
            upstream.remove("group_id");
            upstream.put("model", channel.getUpstreamModelName());
            boolean anthropic = UpstreamUtil.isAnthropic(channel.getProtocol());
            if (stream && !anthropic) {
                // OpenAI 兼容口径：强制上游回传 usage，便于精确计量
                ObjectNode options = upstream.with("stream_options");
                options.put("include_usage", true);
            }
            if (anthropic) {
                upstream = AnthropicCodecUtil.request(json, upstream, (int) max);
            }

            // 6. 上游调用：根地址归一化 + 按协议生成鉴权头（密文解密在此完成）
            String url = UpstreamUtil.apiRoot(channel.getBaseUrl()) + UpstreamUtil.chatPath(channel.getProtocol());
            Map<String, String> headers =
                    UpstreamUtil.authHeaders(channel.getProtocol(), modelService.decryptChannelKey(channel.getApiKeyCipher()));
            HttpUtil.HttpResult upstreamResp =
                    HttpUtil.post(url, headers, upstream.toString(), num(channel.getTimeoutMs()));
            try {
                // 6.1 截止时间保护：从"请求发起"起算的剩余预算耗尽后强制关流
                ScheduledFuture<?> deadline =
                        DEADLINES.schedule(
                                () -> {
                                    try {
                                        upstreamResp.body.close();
                                    } catch (IOException ignored) {
                                    }
                                },
                                Math.max(
                                        1,
                                        num(channel.getTimeoutMs())
                                                - (System.currentTimeMillis() - start)),
                                TimeUnit.MILLISECONDS);
                try {
                    if (upstreamResp.status < 200 || upstreamResp.status >= 300) {
                        throw GatewayUpstreamException.http(requestId, upstreamResp.status, upstreamResp.body, json);
                    }

                    // 7. 响应处理：非流式整体解析 / 流式逐帧透传，同时收集 usage 与输出 token 估算
                    Map<String, Object> usage;
                    int output = 0;
                    ObjectNode result = null;
                    if (!stream) {
                        JsonNode parsed = json.readTree(upstreamResp.body);
                        if (parsed == null || !parsed.isObject() || parsed.has("error")) {
                            throw GatewayUpstreamException.protocol(requestId, parsed);
                        }
                        result = (ObjectNode) parsed;
                        if (anthropic) {
                            usage = TokenUtil.toMap(json, result.get("usage"));
                            result = AnthropicCodecUtil.response(json, result, code, requestId);
                        } else {
                            if (!result.path("choices").isArray()
                                    || result.path("choices").isEmpty()) {
                                throw GatewayUpstreamException.protocol(requestId, parsed);
                            }
                            usage = TokenUtil.toMap(json, result.get("usage"));
                            result.put("model", code); // 对客户端还原为请求侧模型名
                        }
                        output = TokenUtil.estimate(TokenUtil.outputChars(result));
                    } else {
                        response.setContentType("text/event-stream;charset=UTF-8");
                        response.setHeader("Cache-Control", "no-cache");
                        response.setHeader("X-Accel-Buffering", "no");
                        StreamResult streamResult =
                                stream(upstreamResp.body, response, anthropic, code, requestId);
                        usage = streamResult.usage;
                        output = streamResult.output;
                    }

                    // 8. 计量与结算：按上游 usage 归一化 token 口径，回填调用上下文后落库
                    GatewayUsageDto log = billingService.metering(model, usage, input, output);
                    log.setIsFree(Objects.equals(model.getFree(), 1) ? 1 : 0);
                    log.setRequestId(requestId);
                    log.setUserId(userId);
                    log.setModelId(model.getId());
                    log.setGroupId(groupId);
                    log.setChannelId(channel.getId());
                    log.setModelCode(code);
                    log.setStatus("SUCCESS");
                    log.setLatencyMs(Math.toIntExact(System.currentTimeMillis() - start));
                    log.setHttpStatus(upstreamResp.status);
                    log.setStream(stream ? 1 : 0);
                    billingService.settle(reserve, log);
                    settled = true;

                    // 9. 响应收尾：流式补发 usage/[DONE]，非流式回写 JSON
                    if (stream) {
                        if (anthropic
                                && req.path("stream_options").path("include_usage").asBoolean()) {
                            // Anthropic 上游没有 OpenAI 式 usage 帧：结算后补发一条标准 usage 事件
                            ObjectNode meter =
                                    AnthropicCodecUtil.chunk(
                                            json, code, requestId, json.createObjectNode(), null);
                            meter.set("choices", json.createArrayNode());
                            meter.set("usage", usageJson(log));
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
                    upstreamResp.body.close();
                } catch (IOException ignored) {
                }
            }
        } catch (Exception e) {
            if (e instanceof PlatformException && !(e instanceof GatewayUpstreamException)) {
                throw (PlatformException) e;
            }
            GatewayUpstreamException failure = e instanceof GatewayUpstreamException
                    ? (GatewayUpstreamException) e
                    : GatewayUpstreamException.unexpected(requestId, e,
                            System.currentTimeMillis() - start >= num(channel.getTimeoutMs()));
            LOGGER.warn("模型调用失败 modelCode={} groupId={} channelId={} stream={} exception={} error={}",
                    code, groupId, channel.getId(), stream, e.getClass().getSimpleName(), failure.error());
            // 流已提交时，用 SSE 错误帧收尾；未提交时由异常处理器输出 HTTP 502。
            if (response.isCommitted()) {
                try {
                    response.getOutputStream()
                            .write(
                                    ("data: " + json.writeValueAsString(
                                            java.util.Collections.singletonMap("error", failure.error())) + "\n\n")
                                            .getBytes(StandardCharsets.UTF_8));
                    response.flushBuffer();
                } catch (IOException ignored) {
                }
                return;
            }
            throw failure;
        } finally {
            // 未成功结算的预扣一律退款，保证账务闭环
            if (!settled) {
                billingService.refund(reserve);
            }
        }
    }

    /**
     * 按分组策略选道：
     * strategy=1 固定取最高优先级（routes 已升序，取首条）；
     * 其余策略按轮询游标对路由数取模，实现负载分摊。
     */
    private GatewayChannelDto pick(List<GatewayChannelDto> routes, long groupId, long strategy) {
        if (strategy == 1) {
            return routes.get(0);
        }
        long cursor =
                cursors.computeIfAbsent(groupId, k -> new AtomicLong()).getAndIncrement();
        // 使用 floorMod(long, long) 重载：Java 8 没有 floorMod(long, int)（Java 9 才新增），
        // 若命中 Java 9+ 签名，在 JDK 8 运行时会抛 NoSuchMethodError。
        return routes.get((int) Math.floorMod(cursor, (long) routes.size()));
    }

    /**
     * SSE 流式转发：逐帧读取上游 data 行，OpenAI 直接透传（仅覆盖 model 口径），
     * Anthropic 事件流经 {@link AnthropicCodecUtil#convertStreamEvent} 转为 OpenAI chunk。
     * 累计 usage 与输出字符数；上游未正常终止（缺 [DONE]/message_stop）视为失败。
     */
    private StreamResult stream(
            InputStream body,
            HttpServletResponse response,
            boolean anthropic,
            String code,
            String id)
            throws IOException {
        BufferedReader reader =
                new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
        Map<String, Object> usage = null;
        String line;
        boolean done = false;
        long chars = 0;
        int toolIndex = -1;
        while ((line = reader.readLine()) != null) {
            if (!line.startsWith("data:")) {
                continue; // SSE 规范：仅处理 data 帧（event:/注释行忽略）
            }
            String data = line.substring(5).trim();
            if (data.isEmpty()) {
                continue;
            }
            if (data.equals("[DONE]")) {
                done = true; // OpenAI 结束标记
                break;
            }
            JsonNode node = json.readTree(data);
            if (node == null || !node.isObject() || node.has("error") || node.path("type").asText().equals("error")) {
                throw GatewayUpstreamException.protocol(id, node);
            }
            ObjectNode outgoing;
            if (!anthropic) {
                // OpenAI 协议：透传 chunk，最后一个 chunk 携带 usage
                if (node.has("usage") && !node.get("usage").isNull()) {
                    usage = TokenUtil.toMap(json, node.get("usage"));
                }
                outgoing = (ObjectNode) node;
                outgoing.put("model", code);
                chars += TokenUtil.outputChars(node);
            } else {
                // Anthropic 协议：事件 → OpenAI chunk（usage 覆盖/合并、工具索引状态回传）
                AnthropicCodecUtil.StreamEvent streamEvent =
                        AnthropicCodecUtil.convertStreamEvent(json, node, code, id, toolIndex);
                toolIndex = streamEvent.toolIndex;
                if (streamEvent.usage != null) {
                    if (streamEvent.usageMerge) {
                        if (usage == null) {
                            usage = new LinkedHashMap<String, Object>();
                        }
                        usage.putAll(streamEvent.usage);
                    } else {
                        usage = streamEvent.usage;
                    }
                }
                chars += streamEvent.chars;
                if (streamEvent.outgoing == null) {
                    continue; // ping 等无关事件不转发
                }
                outgoing = streamEvent.outgoing;
                done = streamEvent.done;
            }
            response.getOutputStream()
                    .write(("data: " + outgoing + "\n\n").getBytes(StandardCharsets.UTF_8));
            response.flushBuffer();
            if (done) {
                break;
            }
        }
        if (!done) {
            throw new GatewayUpstreamException(id, null, GatewayUpstreamException.Reason.INCOMPLETE_STREAM);
        }
        return new StreamResult(usage, TokenUtil.estimate(chars));
    }

    /** 由计量结果构造 OpenAI usage 结构（含 prompt_tokens_details.cached_tokens）。 */
    private ObjectNode usageJson(GatewayUsageDto log) {
        ObjectNode usageNode =
                json.createObjectNode()
                        .put("prompt_tokens", num(log.getInputTokens()))
                        .put("completion_tokens", num(log.getOutputTokens()))
                        .put("total_tokens", num(log.getTotalTokens()));
        usageNode.set(
                "prompt_tokens_details",
                json.createObjectNode().put("cached_tokens", num(log.getCachedTokens())));
        return usageNode;
    }

}
