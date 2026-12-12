package com.agentforge.backend.common.platform;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class Values {
    private Values() {}

    public static long num(Object v) {
        return Long.parseLong(String.valueOf(v));
    }

    public static BigDecimal dec(Object v) {
        return v == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(v));
    }

    public static boolean yes(Object v) {
        return Boolean.TRUE.equals(v) || "1".equals(String.valueOf(v));
    }

    public static Map<String, Object> row(Object... args) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (int i = 0; i < args.length; i += 2) {
            m.put(String.valueOf(args[i]), args[i + 1]);
        }
        return m;
    }

    public static String text(Map<String, Object> m, String k) {
        return String.valueOf(m.getOrDefault(k, ""));
    }

    public static void require(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            if (m.get(k) == null || text(m, k).trim().isEmpty()) {
                throw PlatformException.bad(k + " 不能为空");
            }
        }
    }

    public static void url(String s) {
        try {
            java.net.URI u = java.net.URI.create(s);
            Set<String> schemes = new HashSet<String>(Arrays.asList("http", "https"));
            if (!schemes.contains(u.getScheme())
                    || u.getHost() == null
                    || u.getUserInfo() != null
                    || u.getQuery() != null
                    || u.getFragment() != null) {
                throw new Exception();
            }
        } catch (Exception e) {
            throw PlatformException.bad("请输入有效的 HTTP(S) 根地址");
        }
    }
}
