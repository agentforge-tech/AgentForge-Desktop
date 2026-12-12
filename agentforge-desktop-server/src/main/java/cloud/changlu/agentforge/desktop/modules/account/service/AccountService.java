package cloud.changlu.agentforge.desktop.modules.account.service;

import cloud.changlu.agentforge.desktop.config.DesktopProperties;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelSource;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.ModelConfig;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformModelConfig;
import cloud.changlu.agentforge.model.registry.enums.LlmEnum;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

import javax.crypto.*;
import javax.crypto.spec.*;

/** Platform credentials stay in the local runtime; never returned to the renderer. */
@Service
public class AccountService {
    private final DesktopProperties properties;
    private final ObjectMapper json;
    private final RestTemplate http;
    private final AtomicLong revision = new AtomicLong();
    private ObjectNode session;
    private boolean enabled;
    private List<ModelConfig> models = new ArrayList<ModelConfig>();
    private long fetched;

    public AccountService(DesktopProperties p, ObjectMapper j) {
        properties = p;
        json = j;
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(10000);
        f.setReadTimeout(30000);
        http = new RestTemplate(f);
    }

    public long revision() {
        return revision.get();
    }

    private Path file() {
        return properties.rootPath().resolve("account").resolve("session.enc");
    }

    private void privateFile(Path p) throws Exception {
        try {
            Files.setPosixFilePermissions(
                    p,
                    PosixFilePermissions.fromString(
                            Files.isDirectory(p) ? "rwx------" : "rw-------"));
        } catch (UnsupportedOperationException e) {
            java.io.File f = p.toFile();
            if (!f.setReadable(false, false)
                    || !f.setWritable(false, false)
                    || !f.setReadable(true, true)
                    || !f.setWritable(true, true))
                throw new java.io.IOException("Cannot protect account credentials");
        }
    }

    private byte[] master() throws Exception {
        Path dir = file().getParent();
        Files.createDirectories(dir);
        privateFile(dir);
        Path key = dir.resolve("local.key");
        if (!Files.exists(key)) {
            byte[] b = new byte[32];
            new SecureRandom().nextBytes(b);
            Files.createFile(key);
            privateFile(key);
            Files.write(key, b);
        }
        privateFile(key);
        return Files.readAllBytes(key);
    }

    private void load() {
        if (session != null) return;
        try {
            if (!Files.exists(file())) return;
            byte[] key = master(), b = Files.readAllBytes(file());
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(
                    Cipher.DECRYPT_MODE,
                    new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, b, 0, 12));
            session = (ObjectNode) json.readTree(c.doFinal(b, 12, b.length - 12));
        } catch (Exception e) {
            session = null;
        }
    }

    private void save() {
        try {
            byte[] key = master(), iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(
                    Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, iv));
            byte[] data = c.doFinal(json.writeValueAsBytes(session)),
                    out = new byte[12 + data.length];
            System.arraycopy(iv, 0, out, 0, 12);
            System.arraycopy(data, 0, out, 12, data.length);
            Path temp = file().resolveSibling("session.tmp");
            if (!Files.exists(temp)) Files.createFile(temp);
            privateFile(temp);
            Files.write(temp, out);
            Files.move(temp, file(), StandardCopyOption.REPLACE_EXISTING);
            privateFile(file());
        } catch (Exception e) {
            throw new IllegalArgumentException("无法安全保存账号凭证");
        }
    }

    private String url() {
        return session.path("baseUrl").asText();
    }

    private JsonNode call(String base, String path, HttpMethod method, Object body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null && !token.isEmpty()) headers.setBearerAuth(token);
        try {
            ResponseEntity<JsonNode> response =
                    http.exchange(
                            base + "/open/v1" + path,
                            method,
                            new HttpEntity<Object>(body, headers),
                            JsonNode.class);
            JsonNode r = response.getBody();
            if (r == null || r.path("code").asInt() != 200)
                throw new IllegalArgumentException(
                        r == null ? "平台未返回数据" : r.path("msg").asText("平台请求失败"));
            return r.path("data");
        } catch (HttpStatusCodeException e) {
            if (e.getRawStatusCode() == 401 || e.getRawStatusCode() == 403) {
                enabled = false;
                models.clear();
                revision.incrementAndGet();
                throw new IllegalArgumentException("登录已失效或账号已禁用，请重新登录");
            }
            throw new IllegalArgumentException("平台请求失败（HTTP " + e.getRawStatusCode() + "）");
        } catch (ResourceAccessException e) {
            throw new IllegalArgumentException("无法连接模型管理平台，请检查后台地址或网络");
        }
    }

    private JsonNode call(String path, HttpMethod method, Object body) {
        check();
        return call(url(), path, method, body, session.path("token").asText());
    }

    private void check() {
        if (!enabled
                || session == null
                || session.path("expiresAt").asLong() <= System.currentTimeMillis())
            throw new IllegalArgumentException("请先登录模型管理平台");
    }

    private Map<String, Object> loginBody(Map<String, Object> req) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("username", req.get("username"));
        body.put("password", req.get("password"));
        return body;
    }

    public synchronized Map<String, Object> login(Map<String, Object> req) {
        String base = String.valueOf(req.getOrDefault("baseUrl", "")).trim().replaceAll("/+$", "");
        try {
            java.net.URI u = java.net.URI.create(base);
            if ((!"http".equals(u.getScheme()) && !"https".equals(u.getScheme()))
                    || u.getHost() == null
                    || u.getUserInfo() != null
                    || u.getQuery() != null
                    || u.getFragment() != null) throw new Exception();
        } catch (Exception e) {
            throw new IllegalArgumentException("请配置有效的后台根地址");
        }
        load();
        JsonNode result = call(base, "/auth/login", HttpMethod.POST, loginBody(req), null);
        ObjectNode next =
                json.createObjectNode()
                        .put("baseUrl", base)
                        .put("token", result.path("token").asText())
                        .put(
                                "expiresAt",
                                System.currentTimeMillis()
                                        + result.path("expiresIn").asLong(86400) * 1000);
        next.set("user", result.path("user"));
        String key = req.get("apiKey") == null ? "" : String.valueOf(req.get("apiKey")).trim();
        if (key.isEmpty()
                && session != null
                && base.equals(url())
                && session.path("user").path("id").equals(result.path("user").path("id")))
            key = session.path("apiKey").asText();
        next.put("apiKey", key);
        session = next;
        enabled = true;
        models.clear();
        fetched = 0;
        if (Boolean.TRUE.equals(req.get("resetKey")) || key.isEmpty()) resetKey();
        save();
        revision.incrementAndGet();
        return status();
    }

    public synchronized Map<String, Object> status() {
        load();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean valid =
                session != null && session.path("expiresAt").asLong() > System.currentTimeMillis();
        enabled = valid;
        out.put("loggedIn", valid);
        if (valid) {
            out.put("user", session.path("user"));
            out.put("baseUrl", url());
            out.put("needsKey", session.path("apiKey").asText().isEmpty());
            out.put("credit", credit());
        }
        return out;
    }

    public synchronized JsonNode credit() {
        return call("/desktop/credit", HttpMethod.GET, null);
    }

    public synchronized JsonNode keyInfo() {
        return call("/desktop/api-key", HttpMethod.GET, null);
    }

    public synchronized void resetKey() {
        JsonNode r = call("/desktop/api-key/reset", HttpMethod.POST, Collections.emptyMap());
        session.put("apiKey", r.path("apiKey").asText());
        save();
        revision.incrementAndGet();
    }

    public synchronized void setKey(String key) {
        check();
        if (key == null || !key.startsWith("sk-"))
            throw new IllegalArgumentException("请输入用户 API Key");
        session.put("apiKey", key.trim());
        save();
        revision.incrementAndGet();
    }

    public synchronized void logout() {
        enabled = false;
        session = null;
        models.clear();
        revision.incrementAndGet();
        try {
            Files.deleteIfExists(file());
        } catch (Exception e) {
            throw new IllegalArgumentException("无法清除本地账号凭证");
        }
    }

    public synchronized String apiKey() {
        check();
        String key = session.path("apiKey").asText();
        if (key.isEmpty()) throw new IllegalArgumentException("请在账号设置中填写或重置用户 API Key");
        return key;
    }

    public static long modelId(String code) {
        try {
            byte[] b =
                    MessageDigest.getInstance("SHA-256")
                            .digest(code.getBytes(StandardCharsets.UTF_8));
            long value = 0;
            for (int i = 0; i < 6; i++) value = (value << 8) | (b[i] & 255);
            return -(value + 1);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public synchronized List<ModelConfig> models() {
        if (!enabled || session == null) return Collections.emptyList();
        if (session.path("expiresAt").asLong() <= System.currentTimeMillis()) {
            enabled = false;
            models.clear();
            revision.incrementAndGet();
            return Collections.emptyList();
        }
        check();
        if (System.currentTimeMillis() - fetched > 30000) {
            JsonNode data = call("/desktop/models", HttpMethod.GET, null);
            List<ModelConfig> next = new ArrayList<ModelConfig>();
            Set<Long> ids = new HashSet<Long>();
            for (JsonNode n : data.path("models")) {
                PlatformModelConfig platform = new PlatformModelConfig();
                JsonNode idNode = n.path("modelId");
                platform.modelId = idNode.isIntegralNumber() ? idNode.longValue() : null;
                platform.code = n.path("code").asText();
                platform.free = n.path("free").asBoolean();
                platform.priceLabel = n.path("priceLabel").asText();
                platform.supportsTool = n.path("supportsTool").asBoolean();
                platform.tags = json.convertValue(n.path("tags"), List.class);

                ModelConfig m = new ModelConfig();
                m.source = ModelSource.PLATFORM;
                m.platformModelConfig = platform;
                m.id = modelId(platform.code);
                if (!ids.add(m.id)) throw new IllegalArgumentException("内置模型 ID 冲突");
                m.name = n.path("displayName").asText();
                m.provider = LlmEnum.OPENAI.getCode();
                m.modelName = platform.code;
                m.url = url() + "/v1";
                m.apiKey = "";
                m.supportsImage = n.path("supportsImage").asBoolean();
                next.add(m);
            }
            models = next;
            fetched = System.currentTimeMillis();
        }
        return new ArrayList<ModelConfig>(models);
    }
}
