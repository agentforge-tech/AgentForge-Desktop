package cloud.changlu.agentforge.desktop.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 桌面后端系统代理自动适配。
 *
 * <p>JDK 的 {@code HttpURLConnection} 默认<b>不会</b>使用 macOS 系统代理，且 {@code
 * -Djava.net.useSystemProxies=true} 在 macOS + JDK8 上实测仍为 {@code DIRECT}。 本工具在应用启动最早期读取代理并按 JDK 约定写入
 * {@code http(s).proxyHost/Port}：
 *
 * <ol>
 *   <li>若已显式设置 {@code http.proxyHost}/{@code https.proxyHost}/{@code socksProxyHost}，保持不变；
 *   <li>读取环境变量 {@code HTTPS_PROXY}/{@code HTTP_PROXY}/{@code ALL_PROXY}；
 *   <li>macOS 读取 {@code scutil --proxy}（Clash 等开启系统代理时会填 HTTPProxy/HTTPSProxy/Port）；
 *   <li>其它系统回退为 {@code java.net.useSystemProxies=true}（Windows 可读系统代理）。
 * </ol>
 *
 * <p>同时确保 {@code localhost/127.0.0.1} 不走代理，避免影响本地服务与账号接口。
 */
public final class DesktopSystemProxySupport {

    private static final Logger log = LoggerFactory.getLogger(DesktopSystemProxySupport.class);
    private static final String DEFAULT_NON_PROXY_HOSTS = "localhost|127.*|[::1]";

    private static final Pattern ENABLE_PATTERN =
            Pattern.compile("(?m)^\\s*(HTTP|HTTPS|SOCKS)Enable\\s*:\\s*(\\d+)");
    private static final Pattern PROXY_PATTERN =
            Pattern.compile("(?m)^\\s*(HTTP|HTTPS|SOCKS)Proxy\\s*:\\s*([^\\s]+)");
    private static final Pattern PORT_PATTERN =
            Pattern.compile("(?m)^\\s*(HTTP|HTTPS|SOCKS)Port\\s*:\\s*(\\d+)");

    private DesktopSystemProxySupport() {}

    /** 在 Spring 启动前调用。 */
    public static void configure() {
        try {
            if (hasExplicitProxy()) {
                applyDefaultNonProxyHosts();
                log.info(
                        "system proxy auto-detect skipped: proxy already configured (http={}:{}, https={}:{}, socks={}:{})",
                        System.getProperty("http.proxyHost", ""),
                        System.getProperty("http.proxyPort", ""),
                        System.getProperty("https.proxyHost", ""),
                        System.getProperty("https.proxyPort", ""),
                        System.getProperty("socksProxyHost", ""),
                        System.getProperty("socksProxyPort", ""));
                return;
            }
            boolean applied =
                    applyProxyUrl(
                            firstText(
                                    env("HTTPS_PROXY"),
                                    env("https_proxy"),
                                    env("ALL_PROXY"),
                                    env("all_proxy"),
                                    env("HTTP_PROXY"),
                                    env("http_proxy")));
            if (!applied && isMac()) {
                applied = applyMacSystemProxy(readScutilProxy());
            }
            if (!applied) {
                System.setProperty("java.net.useSystemProxies", "true");
            }
            applyDefaultNonProxyHosts();
            log.info(
                    "system proxy configured: http={}:{}, https={}:{}, socks={}:{}, useSystemProxies={}",
                    System.getProperty("http.proxyHost", ""),
                    System.getProperty("http.proxyPort", ""),
                    System.getProperty("https.proxyHost", ""),
                    System.getProperty("https.proxyPort", ""),
                    System.getProperty("socksProxyHost", ""),
                    System.getProperty("socksProxyPort", ""),
                    System.getProperty("java.net.useSystemProxies", "false"));
        } catch (RuntimeException e) {
            log.warn("system proxy configuration failed, fallback to direct", e);
        }
    }

    private static boolean hasExplicitProxy() {
        return isSet("http.proxyHost") || isSet("https.proxyHost") || isSet("socksProxyHost");
    }

    static boolean applyProxyUrl(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return false;
        }
        String value = raw.trim();
        String scheme = "http";
        int schemeIdx = value.indexOf("://");
        if (schemeIdx > 0) {
            scheme = value.substring(0, schemeIdx).toLowerCase();
            value = value.substring(schemeIdx + 3);
        }
        int slash = value.indexOf('/');
        if (slash >= 0) {
            value = value.substring(0, slash);
        }
        int at = value.lastIndexOf('@');
        if (at >= 0) {
            value = value.substring(at + 1);
        }
        String host;
        int port;
        if (value.startsWith("[")) {
            int end = value.indexOf(']');
            if (end < 0) {
                return false;
            }
            host = value.substring(1, end);
            int colon =
                    end + 1 < value.length() && value.charAt(end + 1) == ':'
                            ? value.indexOf(':', end + 1)
                            : -1;
            port = colon > 0 ? parsePort(value.substring(colon + 1)) : 0;
        } else {
            int colon = value.lastIndexOf(':');
            if (colon > 0) {
                host = value.substring(0, colon);
                port = parsePort(value.substring(colon + 1));
            } else {
                host = value;
                port = 0;
            }
        }
        if (host.isEmpty()) {
            return false;
        }
        if (scheme.startsWith("socks")) {
            System.setProperty("socksProxyHost", host);
            if (port > 0) {
                System.setProperty("socksProxyPort", String.valueOf(port));
            }
            System.setProperty("socksProxyVersion", "5");
            return true;
        }
        int effectivePort = port > 0 ? port : ("https".equals(scheme) ? 443 : 80);
        System.setProperty("http.proxyHost", host);
        System.setProperty("http.proxyPort", String.valueOf(effectivePort));
        System.setProperty("https.proxyHost", host);
        System.setProperty("https.proxyPort", String.valueOf(effectivePort));
        return true;
    }

    static boolean applyMacSystemProxy(String output) {
        if (output == null || output.trim().isEmpty()) {
            return false;
        }
        Integer httpEnabled = intGroup(ENABLE_PATTERN, output, "HTTP", 0);
        Integer httpsEnabled = intGroup(ENABLE_PATTERN, output, "HTTPS", 0);
        Integer socksEnabled = intGroup(ENABLE_PATTERN, output, "SOCKS", 0);
        String httpHost = group(PROXY_PATTERN, output, "HTTP");
        int httpPort = intGroup(PORT_PATTERN, output, "HTTP", 0);
        String httpsHost = group(PROXY_PATTERN, output, "HTTPS");
        int httpsPort = intGroup(PORT_PATTERN, output, "HTTPS", 0);
        String socksHost = group(PROXY_PATTERN, output, "SOCKS");
        int socksPort = intGroup(PORT_PATTERN, output, "SOCKS", 0);

        boolean applied = false;
        if (httpsEnabled != null && httpsEnabled == 1 && hasText(httpsHost)) {
            System.setProperty("https.proxyHost", httpsHost);
            if (httpsPort > 0) {
                System.setProperty("https.proxyPort", String.valueOf(httpsPort));
            }
            if (httpEnabled == null || httpEnabled == 0) {
                System.setProperty("http.proxyHost", httpsHost);
                if (httpsPort > 0) {
                    System.setProperty("http.proxyPort", String.valueOf(httpsPort));
                }
            }
            applied = true;
        }
        if (httpEnabled != null && httpEnabled == 1 && hasText(httpHost)) {
            System.setProperty("http.proxyHost", httpHost);
            if (httpPort > 0) {
                System.setProperty("http.proxyPort", String.valueOf(httpPort));
            }
            if (!System.getProperties().containsKey("https.proxyHost")) {
                System.setProperty("https.proxyHost", httpHost);
                if (httpPort > 0) {
                    System.setProperty("https.proxyPort", String.valueOf(httpPort));
                }
            }
            applied = true;
        }
        if (socksEnabled != null && socksEnabled == 1 && hasText(socksHost)) {
            System.setProperty("socksProxyHost", socksHost);
            if (socksPort > 0) {
                System.setProperty("socksProxyPort", String.valueOf(socksPort));
            }
            System.setProperty("socksProxyVersion", "5");
            applied = true;
        }
        return applied;
    }

    private static String readScutilProxy() {
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder("/usr/sbin/scutil", "--proxy");
            builder.redirectErrorStream(true);
            process = builder.start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader reader =
                    new BufferedReader(
                            new InputStreamReader(
                                    process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    out.append(line).append('\n');
                }
            }
            process.waitFor(2, TimeUnit.SECONDS);
            return out.toString();
        } catch (Exception e) {
            log.debug("read macOS system proxy failed: {}", e.getMessage());
            return null;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroy();
            }
        }
    }

    private static void applyDefaultNonProxyHosts() {
        if (!isSet("http.nonProxyHosts")) {
            System.setProperty("http.nonProxyHosts", DEFAULT_NON_PROXY_HOSTS);
        }
    }

    private static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    private static String env(String name) {
        String value = System.getenv(name);
        return value == null ? "" : value;
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static boolean isSet(String key) {
        String value = System.getProperty(key);
        return value != null && !value.trim().isEmpty();
    }

    private static int parsePort(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static String group(Pattern pattern, String text, String name) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            if (name.equals(matcher.group(1))) {
                return matcher.group(2);
            }
        }
        return "";
    }

    private static Integer intGroup(Pattern pattern, String text, String name, int fallback) {
        String value = group(pattern, text, name);
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
