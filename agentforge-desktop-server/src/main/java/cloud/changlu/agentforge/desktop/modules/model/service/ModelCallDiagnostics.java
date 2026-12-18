package cloud.changlu.agentforge.desktop.modules.model.service;

import cloud.changlu.agentforge.model.exception.ModelException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从模型 SDK 保留的错误响应提取可展示的诊断字段。 */
public final class ModelCallDiagnostics {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern REQUEST_ID =
            Pattern.compile("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}");
    private static final Pattern LEGACY_STATUS = Pattern.compile("上游请求失败（([1-5][0-9]{2})）");

    private ModelCallDiagnostics() {}

    public static String message(Throwable error) {
        String diagnosis = describe(error);
        if (diagnosis != null) return diagnosis;
        if (error == null) return "未知错误";
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    public static String describe(Throwable error) {
        for (int depth = 0; error != null && depth < 16; depth++, error = error.getCause()) {
            if (error instanceof ModelException && ((ModelException) error).statusCode() != null) {
                return describeHttp((ModelException) error);
            }
        }
        return null;
    }

    private static String describeHttp(ModelException failure) {
        int status = failure.statusCode();
        JsonNode error = readError(failure.responseBody());
        boolean gatewayError =
                error != null && "UPSTREAM_ERROR".equals(error.path("code").asText());
        String reason = gatewayError ? reason(error.path("reason").asText()) : null;
        int upstream = gatewayError ? error.path("upstream_status").asInt(0) : 0;
        if (gatewayError && upstream == 0) {
            Matcher legacy = LEGACY_STATUS.matcher(error.path("message").asText());
            if (legacy.matches()) upstream = Integer.parseInt(legacy.group(1));
        }
        if (reason == null) reason = statusReason(upstream != 0 ? upstream : status);
        StringBuilder message =
                new StringBuilder(reason)
                        .append(gatewayError ? "（网关 HTTP " : "（HTTP ")
                        .append(status);
        if (upstream >= 100 && upstream <= 599) {
            message.append("，上游 HTTP ").append(upstream);
        }
        String requestId = gatewayError ? error.path("request_id").asText() : "";
        if (REQUEST_ID.matcher(requestId).matches()) message.append("，请求 ID ").append(requestId);
        return message.append('）').toString();
    }

    private static JsonNode readError(String body) {
        if (body == null || body.length() > 8192) return null;
        try {
            JsonNode parsed = JSON.readTree(body);
            return parsed == null ? null : parsed.get("error");
        } catch (IOException ignored) {
            return null;
        }
    }

    private static String reason(String code) {
        switch (code) {
            case "AUTHENTICATION_FAILED":
                return "上游渠道鉴权失败";
            case "PERMISSION_DENIED":
                return "上游渠道没有调用权限";
            case "MODEL_NOT_FOUND":
                return "上游未找到该模型";
            case "ENDPOINT_OR_MODEL_NOT_FOUND":
                return "上游接口地址或模型不存在";
            case "QUOTA_EXCEEDED":
                return "上游账号额度不足";
            case "RATE_LIMITED":
                return "上游渠道限流";
            case "CONTEXT_TOO_LONG":
                return "上游模型的上下文长度超限";
            case "INVALID_REQUEST":
                return "上游拒绝了请求参数";
            case "UPSTREAM_UNAVAILABLE":
                return "上游服务暂不可用";
            case "HTTP_ERROR":
                return "上游返回错误状态";
            case "TIMEOUT":
                return "上游请求超时";
            case "CONNECTION_FAILED":
                return "无法连接上游服务";
            case "INVALID_RESPONSE":
                return "上游响应格式异常";
            case "INCOMPLETE_STREAM":
                return "上游流式响应未正常结束";
            case "RESPONSE_INTERRUPTED":
                return "读取上游响应时连接中断";
            case "GATEWAY_FAILURE":
                return "网关处理模型请求失败";
            default:
                return null;
        }
    }

    private static String statusReason(int status) {
        switch (status) {
            case 400:
            case 422:
                return "模型请求参数被拒绝";
            case 401:
                return "模型接口鉴权失败";
            case 402:
                return "模型账号额度不足";
            case 403:
                return "模型接口拒绝访问";
            case 404:
                return "模型接口地址或模型不存在";
            case 408:
            case 504:
                return "模型请求超时";
            case 429:
                return "模型接口限流";
            default:
                return status >= 500 ? "模型服务暂不可用" : "模型调用失败";
        }
    }
}
