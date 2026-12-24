package com.agentforge.backend.modules.gateway.service;

import static com.agentforge.backend.common.platform.Values.num;
import static com.agentforge.backend.common.platform.Values.yes;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayGroupDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayReservation;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayUsageDto;
import com.agentforge.backend.modules.gateway.domain.enums.GroupRouteStrategy;
import com.agentforge.backend.modules.gateway.route.ChannelSelector;
import com.agentforge.backend.modules.gateway.route.RouteContext;
import com.agentforge.backend.modules.gateway.route.RouteDecision;
import com.agentforge.backend.modules.gateway.upstream.UpstreamProtocol;
import com.agentforge.backend.modules.gateway.upstream.UpstreamProtocols;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * 模型网关：OpenAI 兼容对话协议入口与上游转发。
 * 主流程只负责编排（选道 → 预扣 → 上游调用 → 计量结算 → 回写），
 * 协议差异（路径/鉴权/请求改写/响应归一）收敛在 gateway.upstream 的策略对象，
 * 寻址与 token 口径等工具逻辑收敛在 gateway.util 与 HttpUtil 中。
 *
 * @author changlu
 */
@Service
public class GatewayService {
    private static final Logger LOGGER = LoggerFactory.getLogger(GatewayService.class);
    private static final String GW_LOG_PREFIX = "[gateway][requestId={}] ";
    /** 网关默认请求超时：5 分钟（渠道未配置或配置非法时兜底）。 */
    private static final long DEFAULT_GATEWAY_TIMEOUT_MS = 300_000L;
    @Autowired
    private IGatewayModelService modelService;

    @Autowired
    private IGatewayBillingService billingService;

    @Resource
    private ObjectMapper json;

    @Autowired
    private ChannelSelector channelSelector;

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
     * 参数校验 → 路由选道 → token 估算与积分预扣 → 上游调用（按协议策略）→ 计量结算 → 响应回写。
     * 流式/非流式均支持；协议差异由 {@link UpstreamProtocol} 实现承担。
     */
    public void chat(
            long userId,
            ObjectNode req,
            HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {
        String requestId = UUID.randomUUID().toString();
        long start = System.currentTimeMillis();
        GatewayRequestTrace trace = new GatewayRequestTrace(requestId, start, userId);
        if (req != null && req.path("model").isTextual()) {
            trace.setModel(req.path("model").asText());
        }
        if (req != null) {
            trace.setStream(req.path("stream").asBoolean(false));
        }
        response.setHeader("X-Request-Id", requestId);
        int estimatedInput =
                req == null || req.path("messages") == null
                        ? 0
                        : TokenUtil.estimate(
                                req.path("messages").toString().length()
                                        + req.path("tools").toString().length());
        LOGGER.info(
                GW_LOG_PREFIX
                        + "request.start userId={} model={} stream={} messages={} tools={} estInputTokens={}",
                requestId,
                userId,
                trace.getModel(),
                trace.isStream(),
                req == null || req.path("messages") == null ? 0 : req.path("messages").size(),
                req == null || !req.path("tools").isArray() ? 0 : req.path("tools").size(),
                estimatedInput);
        try {
            doChat(userId, req, request, response, trace);
        } catch (Exception e) {
            if (trace.getError() == null) {
                trace.setError(e.getClass().getSimpleName());
            }
            throw e;
        } finally {
            LOGGER.info(
                    GW_LOG_PREFIX
                            + "request.end userId={} model={} groupId={} channelId={} stream={} status={} elapsedMs={} attempts={} httpStatus={} inputTokens={} outputTokens={} cachedTokens={} credits={} error={} logInfo={}",
                    requestId,
                    userId,
                    trace.getModel(),
                    trace.getGroupId(),
                    trace.getChannelId(),
                    trace.isStream(),
                    trace.getStatus(),
                    System.currentTimeMillis() - start,
                    trace.getAttempt(),
                    trace.getHttpStatus(),
                    trace.getInputTokens(),
                    trace.getOutputTokens(),
                    trace.getCachedTokens(),
                    trace.getCredits(),
                    trace.getError(),
                    trace.getLogInfo());
        }
    }

    private void doChat(
            long userId,
            ObjectNode req,
            HttpServletRequest request,
            HttpServletResponse response,
            GatewayRequestTrace trace)
            throws IOException {
        String requestId = trace.getRequestId();
        long start = trace.getStartedAt();
        // 1. 入参校验：model 必填 + messages 非空数组
        if (!req.path("messages").isArray()
                || req.path("messages").isEmpty()
                || !req.path("model").isTextual()) {
            throw PlatformException.bad("model 与 messages 必填");
        }
        String code = req.path("model").asText();
        trace.setModel(code);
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

        // 3. 构造路由上下文：策略 3 会按用户/会话信号做缓存亲和
        final long groupId = num(groupConfig.getId());
        trace.setGroupId(groupId);
        GroupRouteStrategy strategy = GroupRouteStrategy.of(groupConfig.getStrategy());
        RouteContext routeContext =
                new RouteContext(
                        userId,
                        groupId,
                        code,
                        strategy,
                        firstHeader(
                                request,
                                "x-session-id",
                                "session_id",
                                "conversation_id",
                                "x-conversation-id",
                                "x-opencode-session",
                                "x-session-affinity"),
                        text(req, "prompt_cache_key"),
                        text(req, "user"),
                        requestId);
        LOGGER.info(
                GW_LOG_PREFIX
                        + "route.context userId={} groupId={} modelCode={} strategy={} hasSession={} hasPromptCacheKey={}",
                requestId,
                userId,
                groupId,
                code,
                strategy.getCode(),
                routeContext.getSessionId() != null,
                routeContext.getPromptCacheKey() != null);

        // 4. 输入 token 粗估（~4 字符/token）+ 输出上限校验，随后按"输入+最大输出"预扣积分
        boolean stream = req.path("stream").asBoolean(false);
        trace.setStream(stream);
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

        Set<Long> excluded = new HashSet<Long>();
        GatewayChannelDto lastChannel = null;
        String routeReason = RouteDecision.INITIAL;
        int attemptUsed = 0;

        try {
            for (int attempt = 1; attempt <= ChannelSelector.maxAttempts(); attempt++) {
                attemptUsed = attempt;
                RouteDecision decision = channelSelector.select(routeContext, routes, excluded);
                GatewayChannelDto channel = decision.getChannel();
                lastChannel = channel;
                routeReason = attempt > 1 ? "FAILOVER" : decision.getReason();
                trace.setAttempt(attempt);
                trace.setChannelId(channel.getId());

                response.setHeader("X-Route-Strategy", String.valueOf(strategy.getCode()));
                response.setHeader("X-Route-Reason", routeReason);
                response.setHeader("X-Route-Attempts", String.valueOf(attempt));
                response.setHeader("X-Cache-Affinity", decision.isStickyHit() ? "HIT" : "MISS");

                try {
                    // 5. 组装上游请求体：协议差异全部收敛到策略对象，转发层不再按协议分支
                    UpstreamProtocol protocol = UpstreamProtocols.of(channel.getProtocol());
                    ObjectNode upstream = req.deepCopy();
                    upstream.remove("group_id");
                    upstream.put("model", channel.getUpstreamModelName());
                    upstream = protocol.prepareRequest(json, upstream, stream, (int) max);

                    // 6. 上游调用：根地址归一化 + 按协议生成鉴权头（密文解密在此完成）
                    String url = UpstreamUtil.apiRoot(channel.getBaseUrl()) + protocol.chatPath();
                    Map<String, String> headers =
                            protocol.authHeaders(
                                    modelService.decryptChannelKey(channel.getApiKeyCipher()));
                    HttpUtil.HttpResult upstreamResp;
                    try {
                        upstreamResp =
                                HttpUtil.post(
                                        url, headers, upstream.toString(), timeoutMs(channel));
                    } catch (Exception e) {
                        throw GatewayUpstreamException.unexpected(
                                requestId,
                                e,
                                System.currentTimeMillis() - start >= timeoutMs(channel));
                    }
                    trace.setHttpStatus(upstreamResp.status);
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
                                                timeoutMs(channel)
                                                        - (System.currentTimeMillis() - start)),
                                        TimeUnit.MILLISECONDS);
                        try {
                            if (upstreamResp.status < 200 || upstreamResp.status >= 300) {
                                throw GatewayUpstreamException.http(
                                        requestId, upstreamResp.status, upstreamResp.body, json);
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
                                // 用量必须取自上游原始结构：Anthropic 归一后会改写 usage 字段
                                usage = TokenUtil.toMap(json, result.get("usage"));
                                result = protocol.normalizeResponse(json, result, code, requestId);
                                if (!result.path("choices").isArray()
                                        || result.path("choices").isEmpty()) {
                                    throw GatewayUpstreamException.protocol(requestId, parsed);
                                }
                                output = TokenUtil.estimate(TokenUtil.outputChars(result));
                            } else {
                                response.setContentType("text/event-stream;charset=UTF-8");
                                response.setHeader("Cache-Control", "no-cache");
                                response.setHeader("X-Accel-Buffering", "no");
                                StreamResult streamResult =
                                        stream(upstreamResp.body, response, protocol, code, requestId);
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
                            trace.setStatus("SUCCESS");
                            trace.setHttpStatus(upstreamResp.status);
                            trace.setInputTokens(
                                    log.getInputTokens() != null ? log.getInputTokens() : input);
                            trace.setOutputTokens(
                                    log.getOutputTokens() != null ? log.getOutputTokens() : output);
                            trace.setCachedTokens(
                                    log.getCachedTokens() != null ? log.getCachedTokens() : 0);
                            trace.setCredits(
                                    log.getCreditsCharged() != null
                                            ? log.getCreditsCharged()
                                            : log.getCredits());
                            channelSelector.onSuccess(routeContext, decision);

                            // 9. 响应收尾：流式补发 usage/[DONE]，非流式回写 JSON
                            if (stream) {
                                // 是否补发用量帧由协议决定（Anthropic 无 stream_options）
                                if (protocol.requiresTrailingUsage(req)) {
                                    ObjectNode meter =
                                            protocol.trailingUsageChunk(
                                                    json, code, requestId, usageJson(log));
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
                            break;
                        } finally {
                            deadline.cancel(false);
                        }
                    } finally {
                        try {
                            upstreamResp.body.close();
                        } catch (IOException ignored) {
                        }
                    }
                } catch (GatewayUpstreamException e) {
                    channelSelector.onFailure(
                            routeContext, decision, e.reasonName(), !e.shouldCircuitChannel());
                    if (!e.isRetryable()
                            || response.isCommitted()
                            || attempt >= ChannelSelector.maxAttempts()) {
                        throw e;
                    }
                    excluded.add(channel.getId());
                    if (excluded.size() >= routes.size()) {
                        // 没有别的渠道可切了，保留原始上游错误，不要变成 503
                        throw e;
                    }
                }
            }

            if (!settled) {
                throw new GatewayUpstreamException(
                        requestId, null, GatewayUpstreamException.Reason.UPSTREAM_UNAVAILABLE);
            }
        } catch (Exception e) {
            if (e instanceof PlatformException && !(e instanceof GatewayUpstreamException)) {
                trace.setStatus("FAILED");
                trace.setError(e.getMessage());
                recordFailureUsage(
                        userId,
                        model,
                        groupId,
                        lastChannel,
                        code,
                        stream,
                        requestId,
                        (PlatformException) e,
                        start,
                        attemptUsed,
                        input,
                        trace);
                throw (PlatformException) e;
            }
            long requestTimeoutMs = timeoutMs(lastChannel);
            GatewayUpstreamException failure = e instanceof GatewayUpstreamException
                    ? (GatewayUpstreamException) e
                    : GatewayUpstreamException.unexpected(requestId, e,
                            System.currentTimeMillis() - start >= requestTimeoutMs);
            trace.setStatus("FAILED");
            trace.setError(failure.reasonName());
            recordFailureUsage(
                    userId,
                    model,
                    groupId,
                    lastChannel,
                    code,
                    stream,
                    requestId,
                    failure,
                    start,
                    attemptUsed,
                    input,
                    trace);
            LOGGER.warn(
                    GW_LOG_PREFIX
                            + "upstream.failure userId={} modelCode={} groupId={} channelId={} attempt={} reason={} routeReason={} stream={} latencyMs={} inputTokens={} upstream={} error={}",
                    requestId,
                    userId,
                    code,
                    groupId,
                    lastChannel == null ? 0L : lastChannel.getId(),
                    attemptUsed,
                    failure.reasonName(),
                    routeReason,
                    stream,
                    System.currentTimeMillis() - start,
                    input,
                    failure.upstreamSnapshot(),
                    failure.error());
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
     * 失败请求同样落一条用量明细（status=FAILED，token 记估算输入，credits 0），
     * 保证「用量监控」能看到失败请求及其原因；落库失败不影响主流程。
     *
     * <p>log_info 内容包含：错误原因、上游 HTTP 状态、路由原因、尝试次数、
     * 上游响应片段（截断），便于按 request_id 追溯全链路日志。
     */
    private void recordFailureUsage(
            long userId,
            GatewayModelDto model,
            long groupId,
            GatewayChannelDto channel,
            String code,
            boolean stream,
            String requestId,
            PlatformException failure,
            long start,
            int attempts,
            int inputTokens,
            GatewayRequestTrace trace) {
        try {
            GatewayUsageDto log = new GatewayUsageDto();
            log.setRequestId(requestId);
            log.setUserId(userId);
            // 表多数列为 NOT NULL DEFAULT：MyBatis 显式传 null 会绕过默认值直接插入 NULL 报错，
            // 失败记录所有数值列统一兜底（无法确定的键值类字段除外，走 usageExists 幂等）。
            log.setModelId(model == null || model.getId() == null ? 0L : model.getId());
            log.setGroupId(groupId);
            log.setChannelId(channel == null || channel.getId() == null ? 0L : channel.getId());
            log.setModelCode(code);
            log.setInputTokens(inputTokens);
            log.setOutputTokens(0);
            log.setTotalTokens(inputTokens);
            log.setIsFree(model == null ? 0 : (Objects.equals(model.getFree(), 1) ? 1 : 0));
            log.setBilledTokens(0);
            log.setCreditMultiplier(model == null
                    ? java.math.BigDecimal.ONE : model.getCreditMultiplier());
            log.setCredits(java.math.BigDecimal.ZERO);
            log.setCreditsCharged(java.math.BigDecimal.ZERO);
            log.setCost(java.math.BigDecimal.ZERO);
            log.setEstimated(1);
            log.setCachedTokens(0);
            log.setCacheCreationTokens(0);
            log.setReasoningTokens(0);
            log.setLatencyMs((int) Math.min(Integer.MAX_VALUE, System.currentTimeMillis() - start));
            // 注意三元运算符类型统一为 int 会对 Integer 拆箱：流内错误 upstreamStatus 为 null 时 NPE，
            // 必须先判空再赋值（表列 NOT NULL，无状态码记 0）。
            log.setHttpStatus(
                    failure instanceof GatewayUpstreamException
                            && ((GatewayUpstreamException) failure).upstreamStatus() != null
                            ? ((GatewayUpstreamException) failure).upstreamStatus()
                            : 0);
            log.setStream(stream ? 1 : 0);
            log.setStatus("FAILED");
            String reason = failure instanceof GatewayUpstreamException
                    ? ((GatewayUpstreamException) failure).reasonName()
                    : (failure != null ? failure.getMessage() : "UNKNOWN");
            log.setErrorMsg(truncate(reason, 500));
            log.setLogInfo(buildFailureLogInfo(failure, attempts, inputTokens));
            if (trace != null) {
                trace.setLogInfo(log.getLogInfo());
            }
            billingService.recordFailure(log);
        } catch (Exception recordError) {
            LOGGER.warn(
                    GW_LOG_PREFIX + "usage.failure.record.error requestId={} reason={}",
                    requestId,
                    recordError.getMessage());
        }
    }

    /** 失败详情（log_info）：原因 + 尝试次数 + 上游响应片段。 */
    private String buildFailureLogInfo(
            PlatformException failure, int attempts, int inputTokens) {
        StringBuilder info = new StringBuilder();
        String reason = failure instanceof GatewayUpstreamException
                ? ((GatewayUpstreamException) failure).reasonName()
                : (failure != null ? failure.getMessage() : "UNKNOWN");
        info.append("reason=").append(reason);
        info.append("; attempts=").append(attempts);
        info.append("; estimatedInputTokens=").append(inputTokens);
        if (failure instanceof GatewayUpstreamException) {
            Integer upstreamStatus = ((GatewayUpstreamException) failure).upstreamStatus();
            if (upstreamStatus != null) {
                info.append("; upstreamStatus=").append(upstreamStatus);
            }
            String snapshot = ((GatewayUpstreamException) failure).upstreamSnapshot();
            if (snapshot != null && !snapshot.isEmpty()) {
                info.append("; upstreamSnapshot=").append(snapshot);
            }
        }
        return truncate(info.toString(), 4000);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) + "..." : value;
    }

    private static long timeoutMs(GatewayChannelDto channel) {
        if (channel == null || channel.getTimeoutMs() == null || channel.getTimeoutMs() <= 0) {
            return DEFAULT_GATEWAY_TIMEOUT_MS;
        }
        return channel.getTimeoutMs();
    }

    /** 读取第一个非空的会话 header。 */
    private static String firstHeader(HttpServletRequest request, String... names) {
        if (request == null) {
            return null;
        }
        for (String name : names) {
            String value = request.getHeader(name);
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return null;
    }

    /** 读取请求体中的文本字段，不存在或非文本返回 null。 */
    private static String text(ObjectNode req, String field) {
        if (req == null || !req.path(field).isTextual()) {
            return null;
        }
        String value = req.path(field).asText();
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    /**
     * SSE 流式转发：逐帧读取上游 data 行，按渠道协议的策略对象归一后下发。
     * OpenAI 直接透传（仅覆盖 model 口径），Anthropic 事件流经策略转成 OpenAI chunk，
     * Xinference 在此之上再把 reasoning_content 归位到 content。
     * 累计 usage 与输出字符数；上游未正常终止（缺 [DONE]/message_stop）视为失败。
     */
    private StreamResult stream(
            InputStream body,
            HttpServletResponse response,
            UpstreamProtocol protocol,
            String code,
            String id)
            throws IOException {
        BufferedReader reader =
                new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
        Map<String, Object> usage = null;
        String line;
        String lastData = null;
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
            lastData = data;
            JsonNode node;
            try {
                node = json.readTree(data);
            } catch (com.fasterxml.jackson.core.JsonProcessingException parseError) {
                // 流内非 JSON 帧：带原始片段抛出，便于定位上游故障（如代理返回的错误页）
                throw GatewayUpstreamException.unexpected(id, parseError, false)
                        .withUpstreamSnapshot(data);
            }
            if (node == null || !node.isObject() || node.has("error") || node.path("type").asText().equals("error")) {
                throw GatewayUpstreamException.protocol(id, node).withUpstreamSnapshot(data);
            }
            // 协议差异全部交给策略对象：用量覆盖/合并、工具索引状态回传、字符统计都在其中
            UpstreamProtocol.StreamChunk chunk =
                    protocol.normalizeChunk(json, node, code, id, toolIndex);
            toolIndex = chunk.toolIndex;
            if (chunk.usage != null) {
                if (chunk.usageMerge) {
                    if (usage == null) {
                        usage = new LinkedHashMap<String, Object>();
                    }
                    usage.putAll(chunk.usage);
                } else {
                    usage = chunk.usage;
                }
            }
            chars += chunk.chars;
            if (chunk.done) {
                done = true;
            }
            if (chunk.outgoing == null) {
                // 结束帧可能没有可下发内容（如 Anthropic message_stop），此处必须退出，
                // 否则会一直读到上游关流，被判成 INCOMPLETE_STREAM。
                if (done) {
                    break;
                }
                continue; // ping 等无关事件不转发
            }
            response.getOutputStream()
                    .write(("data: " + chunk.outgoing + "\n\n").getBytes(StandardCharsets.UTF_8));
            response.flushBuffer();
            if (done) {
                break;
            }
        }
        if (!done) {
            throw new GatewayUpstreamException(
                            id, null, GatewayUpstreamException.Reason.INCOMPLETE_STREAM)
                    .withUpstreamSnapshot(lastData);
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
