package com.agentforge.backend.utils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 基于 JDK HttpURLConnection 的轻量 HTTP 工具（不引入重型 HTTP 客户端依赖）。
 * 面向网关上游透传场景：JSON POST 请求 + GET 探活。
 *
 * @author changlu
 */
public class HttpUtil {

    /** 连接建立超时（毫秒），读超时由调用方按场景指定 */
    private static final int CONNECT_TIMEOUT_MS = 15000;

    private HttpUtil() {}

    /** 上游响应：HTTP 状态码 + 响应体流（body 由调用方负责关闭）。 */
    public static final class HttpResult {
        public final int status;
        public final InputStream body;

        HttpResult(int status, InputStream body) {
            this.status = status;
            this.body = body;
        }
    }

    /**
     * 发起 JSON POST 请求（网关上游透传场景）。
     *
     * @param headers 额外请求头（鉴权等）
     * @param body UTF-8 JSON 请求体
     * @param timeoutMs 读超时（毫秒），下限 1000，上限收敛到 int 范围
     * @return 状态码 + 响应体流（2xx 为正常流，否则为错误流，均不为 null）
     */
    public static HttpResult post(
            String url, Map<String, String> headers, String body, long timeoutMs)
            throws IOException {
        HttpURLConnection conn = open(url, "POST", headers);
        conn.setReadTimeout((int) Math.max(1000, Math.min(Integer.MAX_VALUE, timeoutMs)));
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Accept", "application/json, text/event-stream");
        // 定长流式写出：避免 SDK 自带缓冲带来的额外内存拷贝
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(payload.length);
        OutputStream out = conn.getOutputStream();
        try {
            out.write(payload);
            out.flush();
        } finally {
            out.close();
        }
        return result(conn);
    }

    /**
     * 发起 GET 请求并返回状态码 + 响应体流，供需要读取响应内容的场景（如拉取上游模型列表）使用。
     * body 由调用方负责关闭。
     */
    public static HttpResult get(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection conn = open(url, "GET", headers);
        conn.setReadTimeout(CONNECT_TIMEOUT_MS);
        return result(conn);
    }

    /**
     * 发起 GET 探活请求：仅返回状态码，响应体消费后丢弃。
     * 状态码获取失败向上抛出；响应体读写失败不影响探活结果。
     */
    public static int probe(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection conn = open(url, "GET", headers);
        conn.setReadTimeout(CONNECT_TIMEOUT_MS);
        try {
            int status = conn.getResponseCode();
            InputStream in = body(conn, status);
            if (in != null) {
                try {
                    byte[] buffer = new byte[4096];
                    while (in.read(buffer) != -1) {
                        // 仅消费响应体，保证连接正常回收
                    }
                } finally {
                    try {
                        in.close();
                    } catch (IOException ignored) {
                    }
                }
            }
            return status;
        } catch (IOException ignored) {
            // 响应体阶段的异常不影响状态码；状态码阶段异常已在上方抛出
            throw ignored;
        } finally {
            conn.disconnect();
        }
    }

    /** 默认 User-Agent：部分上游（Cloudflare 防护）会拦截 JDK 默认 UA，导致 403 error code 1010。 */
    private static final String DEFAULT_USER_AGENT = "AgentForge/1.0 (OpenAI-compatible client)";

    /** 建立连接：设置方法、连接超时与自定义请求头。 */
    private static HttpURLConnection open(String url, String method, Map<String, String> headers)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        // 先设置默认 UA，调用方传入的 headers 可覆盖
        conn.setRequestProperty("User-Agent", DEFAULT_USER_AGENT);
        for (Map.Entry<String, String> h : headers.entrySet()) {
            conn.setRequestProperty(h.getKey(), h.getValue());
        }
        return conn;
    }

    /** 统一读取状态码并提取响应体。 */
    private static HttpResult result(HttpURLConnection conn) throws IOException {
        int status = conn.getResponseCode();
        return new HttpResult(status, body(conn, status));
    }

    /** 提取响应体：2xx 取正常流，否则取错误流；均不可用时退化为空流（保证非 null）。 */
    private static InputStream body(HttpURLConnection conn, int status) {
        InputStream in = null;
        try {
            in = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
        } catch (IOException ignored) {
        }
        return in == null ? new ByteArrayInputStream(new byte[0]) : in;
    }
}
