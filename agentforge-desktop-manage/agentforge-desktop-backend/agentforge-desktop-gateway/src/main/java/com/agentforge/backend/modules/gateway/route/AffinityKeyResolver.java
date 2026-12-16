package com.agentforge.backend.modules.gateway.route;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 计算会话亲和键。
 *
 * <p>解析顺序：显式会话头 > prompt_cache_key > user > userId 兜底。只要鉴权成功 userId 一定存在，
 * 所以“只带 API Key + model”的请求也会得到稳定的 Key 级亲和键。
 */
public final class AffinityKeyResolver {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private AffinityKeyResolver() {}

    public static AffinityKey resolve(RouteContext ctx, String scope) {
        String resolvedScope;
        String seed;
        if ("key".equalsIgnoreCase(scope)) {
            resolvedScope = "key";
            seed = String.valueOf(ctx.getUserId());
        } else if (notBlank(ctx.getSessionId())) {
            resolvedScope = "session";
            seed = ctx.getSessionId().trim();
        } else if (notBlank(ctx.getPromptCacheKey())) {
            resolvedScope = "session";
            seed = ctx.getPromptCacheKey().trim();
        } else if (!"session".equalsIgnoreCase(scope) && notBlank(ctx.getUser())) {
            resolvedScope = "user";
            seed = ctx.getUser().trim();
        } else {
            resolvedScope = "key";
            seed = String.valueOf(ctx.getUserId());
        }

        String raw =
                "v1:"
                        + ctx.getGroupId()
                        + ":"
                        + ctx.getModelCode()
                        + ":"
                        + resolvedScope
                        + ":"
                        + seed;
        return new AffinityKey(sha256(raw).substring(0, 32), resolvedScope);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            char[] out = new char[bytes.length * 2];
            for (int i = 0; i < bytes.length; i++) {
                int v = bytes[i] & 0xff;
                out[i * 2] = HEX[v >>> 4];
                out[i * 2 + 1] = HEX[v & 0x0f];
            }
            return new String(out);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
