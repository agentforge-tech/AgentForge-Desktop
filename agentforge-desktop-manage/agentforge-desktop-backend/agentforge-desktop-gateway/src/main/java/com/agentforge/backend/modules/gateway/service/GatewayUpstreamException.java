package com.agentforge.backend.modules.gateway.service;

import com.agentforge.backend.common.platform.PlatformException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.net.ssl.SSLException;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.LinkedHashMap;
import java.util.Map;

/** 上游失败的安全诊断。只返回识别后的原因，不回传原始响应。 */
public final class GatewayUpstreamException extends PlatformException {
    /** 上游响应片段截断上限，避免日志与落库膨胀。 */
    static final int UPSTREAM_SNAPSHOT_MAX = 2048;

    private final String requestId;
    private final Integer upstreamStatus;
    private final Reason reason;
    /** 上游原始响应片段（截断），用于失败排查；成功请求不填充。 */
    private String upstreamSnapshot;

    public GatewayUpstreamException(String requestId, Integer upstreamStatus, Reason reason) {
        super(502, "UPSTREAM_ERROR", reason.message);
        this.requestId = requestId;
        this.upstreamStatus = upstreamStatus;
        this.reason = reason;
    }

    /** 附加上游响应片段（自动截断），用于日志与用量明细落库。 */
    public GatewayUpstreamException withUpstreamSnapshot(String snapshot) {
        if (snapshot == null) {
            return this;
        }
        String compact = snapshot.replace('\n', ' ').replace('\r', ' ').trim();
        this.upstreamSnapshot =
                compact.length() > UPSTREAM_SNAPSHOT_MAX
                        ? compact.substring(0, UPSTREAM_SNAPSHOT_MAX) + "...(truncated)"
                        : compact;
        return this;
    }

    /** 上游响应片段，可能为 null。 */
    public String upstreamSnapshot() {
        return upstreamSnapshot;
    }

    /** 上游 HTTP 状态码，可能为 null（流内错误/连接失败时）。 */
    public Integer upstreamStatus() {
        return upstreamStatus;
    }

    /** 是否为渠道配置错误（不参与熔断）。 */
    public boolean isConfigurationError() {
        return reason.isConfigurationError();
    }

    /** 是否为请求级错误（不参与熔断）：失败源于本次请求，渠道本身健康。 */
    public boolean isRequestScopedError() {
        return reason.isRequestScopedError();
    }

    /** 是否应触发渠道健康度熔断：配置错误与请求级错误均不应熔断。 */
    public boolean shouldCircuitChannel() {
        return !reason.isConfigurationError() && !reason.isRequestScopedError();
    }

    /** 是否值得换一个健康渠道重试。 */
    public boolean isRetryable() {
        switch (reason) {
            case TIMEOUT:
            case CONNECTION_FAILED:
            case RATE_LIMITED:
            case UPSTREAM_UNAVAILABLE:
            case QUOTA_EXCEEDED:
            case AUTHENTICATION_FAILED:
            case PERMISSION_DENIED:
            case MODEL_NOT_FOUND:
            case ENDPOINT_OR_MODEL_NOT_FOUND:
            case INVALID_RESPONSE:
            case RESPONSE_INTERRUPTED:
                return true;
            default:
                return false;
        }
    }

    /** 安全的原因名称，用于日志。 */
    public String reasonName() {
        return reason.name();
    }

    public static GatewayUpstreamException http(String requestId, int status, InputStream body, ObjectMapper json) {
        JsonNode errorNode = readError(body, json);
        Reason reason = providerReason(errorNode);
        GatewayUpstreamException exception =
                new GatewayUpstreamException(requestId, status, reason == null ? httpReason(status) : reason);
        if (errorNode != null) {
            exception.withUpstreamSnapshot(errorNode.toString());
        }
        return exception;
    }

    public static GatewayUpstreamException protocol(String requestId, JsonNode body) {
        Reason reason = providerReason(body == null ? null : body.get("error"));
        GatewayUpstreamException exception =
                new GatewayUpstreamException(requestId, null, reason == null ? Reason.INVALID_RESPONSE : reason);
        if (body != null) {
            exception.withUpstreamSnapshot(body.toString());
        }
        return exception;
    }

    public static GatewayUpstreamException unexpected(String requestId, Exception error, boolean deadlineExceeded) {
        Reason reason = Reason.GATEWAY_FAILURE;
        if (error instanceof SocketTimeoutException || deadlineExceeded && error instanceof IOException) {
            reason = Reason.TIMEOUT;
        } else if (error instanceof UnknownHostException || error instanceof SocketException || error instanceof SSLException) {
            reason = Reason.CONNECTION_FAILED;
        } else if (error instanceof com.fasterxml.jackson.core.JsonProcessingException) {
            reason = Reason.INVALID_RESPONSE;
        } else if (error instanceof IOException) {
            reason = Reason.RESPONSE_INTERRUPTED;
        }
        return new GatewayUpstreamException(requestId, null, reason);
    }

    public Map<String, Object> error() {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("type", code);
        error.put("message", getMessage());
        error.put("reason", reason.name());
        error.put("request_id", requestId);
        if (upstreamStatus != null) {
            error.put("upstream_status", upstreamStatus);
        }
        return error;
    }

    private static JsonNode readError(InputStream body, ObjectMapper json) {
        try {
            byte[] buffer = new byte[4096];
            int length = 0;
            while (length < buffer.length) {
                int read = body.read(buffer, length, buffer.length - length);
                if (read <= 0) break;
                length += read;
            }
            JsonNode parsed = json.readTree(buffer, 0, length);
            return parsed;
        } catch (IOException ignored) {
            return null;
        }
    }

    private static Reason providerReason(JsonNode error) {
        if (error == null) return null;
        if (error.has("error")) {
            error = error.path("error");
        }
        Reason code = providerReason(error.path("code").asText());
        return code == null ? providerReason(error.path("type").asText()) : code;
    }

    private static Reason providerReason(String code) {
        switch (code) {
            case "invalid_api_key": case "authentication_error": return Reason.AUTHENTICATION_FAILED;
            case "permission_error": return Reason.PERMISSION_DENIED;
            case "model_not_found": case "model_not_supported": return Reason.MODEL_NOT_FOUND;
            case "insufficient_quota": case "billing_hard_limit_reached": return Reason.QUOTA_EXCEEDED;
            case "rate_limit_exceeded": case "rate_limit_error": return Reason.RATE_LIMITED;
            case "context_length_exceeded": return Reason.CONTEXT_TOO_LONG;
            case "overloaded_error": return Reason.UPSTREAM_UNAVAILABLE;
            default: return null;
        }
    }

    private static Reason httpReason(int status) {
        switch (status) {
            case 400: case 422: return Reason.INVALID_REQUEST;
            case 401: return Reason.AUTHENTICATION_FAILED;
            case 402: return Reason.QUOTA_EXCEEDED;
            case 403: return Reason.PERMISSION_DENIED;
            case 404: return Reason.ENDPOINT_OR_MODEL_NOT_FOUND;
            case 408: case 504: return Reason.TIMEOUT;
            case 429: return Reason.RATE_LIMITED;
            default: return status >= 500 ? Reason.UPSTREAM_UNAVAILABLE : Reason.HTTP_ERROR;
        }
    }

    /** 上游失败原因：对外只暴露分类语义，不回传原始响应。 */
    public enum Reason {
        AUTHENTICATION_FAILED("上游渠道鉴权失败"),
        PERMISSION_DENIED("上游渠道没有调用权限"),
        MODEL_NOT_FOUND("上游未找到该模型"),
        ENDPOINT_OR_MODEL_NOT_FOUND("上游接口地址或模型不存在"),
        QUOTA_EXCEEDED("上游账号额度不足"),
        RATE_LIMITED("上游渠道限流"),
        CONTEXT_TOO_LONG("上游模型的上下文长度超限"),
        INVALID_REQUEST("上游拒绝了请求参数"),
        UPSTREAM_UNAVAILABLE("上游服务暂不可用"),
        HTTP_ERROR("上游返回错误状态"),
        TIMEOUT("上游请求超时"),
        CONNECTION_FAILED("无法连接上游服务"),
        INVALID_RESPONSE("上游响应格式异常"),
        INCOMPLETE_STREAM("上游流式响应未正常结束"),
        RESPONSE_INTERRUPTED("读取上游响应时连接中断"),
        GATEWAY_FAILURE("网关处理模型请求失败");

        private final String message;

        Reason(String message) {
            this.message = message;
        }

        /**
         * 是否属于「渠道配置错误」。
         *
         * <p>这类失败与上游健康度无关：密钥错、权限不足、模型名写错，反复重试都不会变好，
         * 但同时也不应把渠道标记为不可用——否则后续请求会返回「暂无可用渠道」，把真正的配置问题
         * 掩盖成容量问题，排查成本极高。
         *
         * @return true 表示属于配置类错误，不参与健康度熔断
         */
        public boolean isConfigurationError() {
            switch (this) {
                case AUTHENTICATION_FAILED:
                case PERMISSION_DENIED:
                case MODEL_NOT_FOUND:
                case ENDPOINT_OR_MODEL_NOT_FOUND:
                case INVALID_REQUEST:
                    return true;
                default:
                    return false;
            }
        }

        /**
         * 是否属于「请求级错误」：失败源于本次请求本身（上下文超限、请求内容触发上游报错），
         * 换一个用户/换一段内容依然可能成功，渠道服务本身是健康的。
         *
         * <p>典型线上事故：会话上下文超过上游 llama.cpp n_ctx，上游返回 HTTP 200 +
         * 流式帧内 error（Xinference/llama.cpp 的表现方式）。若把这类错误当渠道故障熔断，
         * 单渠道分组会整组 503「暂无可用渠道」，把可定位的请求问题放大成全局不可用。
         *
         * @return true 表示属于请求级错误，不参与健康度熔断
         */
        public boolean isRequestScopedError() {
            switch (this) {
                case CONTEXT_TOO_LONG:
                case INVALID_RESPONSE:
                    return true;
                default:
                    return false;
            }
        }
    }
}
