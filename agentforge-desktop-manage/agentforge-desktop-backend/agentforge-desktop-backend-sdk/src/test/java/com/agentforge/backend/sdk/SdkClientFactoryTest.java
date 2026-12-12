package com.agentforge.backend.sdk;

import com.agentforge.backend.sdk.client.IApiKeyClient;
import com.agentforge.backend.sdk.client.IAuthClient;
import com.agentforge.backend.sdk.client.ICreditClient;
import com.agentforge.backend.sdk.client.IModelClient;
import com.agentforge.backend.sdk.domain.vo.*;

import com.sun.net.httpserver.*;

import org.junit.jupiter.api.*;

import java.io.*;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SdkClientFactoryTest {
    HttpServer server;
    String base;
    AtomicReference<String> authHeader;
    AtomicReference<String> loginBody;
    AtomicBoolean rejectCredit;

    @BeforeEach
    void setup() throws Exception {
        authHeader = new AtomicReference<String>();
        loginBody = new AtomicReference<String>();
        rejectCredit = new AtomicBoolean(false);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub(
                "/open/v1/auth/login",
                "{\"code\":200,\"data\":{\"token\":\"jwt-token\",\"expiresIn\":3600,"
                        + "\"user\":{\"id\":1,\"username\":\"alice\",\"displayName\":\"Alice\"}}}");
        server.createContext(
                "/open/v1/desktop/credit",
                e -> {
                    authHeader.set(e.getRequestHeaders().getFirst("Authorization"));
                    read(e.getRequestBody());
                    if (rejectCredit.get()) {
                        respond(e, 401, "{\"code\":401,\"msg\":\"token expired\"}");
                        return;
                    }
                    respond(e, 200, "{\"code\":200,\"data\":{\"creditsBalance\":10.5,\"unlimited\":false}}");
                });
        stub(
                "/open/v1/desktop/models",
                "{\"code\":200,\"data\":{\"models\":[{\"code\":\"public-model\",\"displayName\":\"Public\","
                        + "\"free\":true,\"priceLabel\":\"0.29x\",\"supportsImage\":true,\"supportsTool\":false,"
                        + "\"tags\":[\"推荐\"]}]}}");
        stub(
                "/open/v1/desktop/api-key",
                "{\"code\":200,\"data\":{\"id\":9,\"name\":\"桌面端\",\"keyPrefix\":\"sk-ab\",\"status\":\"ACTIVE\"}}");
        stub("/open/v1/desktop/api-key/reset", "{\"code\":200,\"data\":{\"apiKey\":\"sk-reset\"}}");
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void stub(String path, String payload) {
        server.createContext(
                path,
                e -> {
                    authHeader.set(e.getRequestHeaders().getFirst("Authorization"));
                    if (path.endsWith("/auth/login")) loginBody.set(read(e.getRequestBody()));
                    else read(e.getRequestBody());
                    respond(e, 200, payload);
                });
    }

    private static void respond(HttpExchange e, int status, String payload) throws IOException {
        byte[] out = payload.getBytes(StandardCharsets.UTF_8);
        e.getResponseHeaders().set("Content-Type", "application/json");
        e.sendResponseHeaders(status, out.length);
        e.getResponseBody().write(out);
        e.close();
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[1024];
        for (int n; (n = in.read(b)) != -1; ) out.write(b, 0, n);
        return out.toString("UTF-8");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void loginUnwrapsEnvelopeToTypedLoginVo() {
        LoginVo vo = SdkClientFactory.builder().baseUrl(base).build(IAuthClient.class).login("alice", "password123");
        assertEquals("jwt-token", vo.token);
        assertEquals(Integer.valueOf(3600), vo.expiresIn);
        assertEquals(Long.valueOf(1), vo.user.id);
        assertEquals("alice", vo.user.username);
        assertTrue(loginBody.get().contains("\"username\":\"alice\""));
        assertTrue(loginBody.get().contains("\"password\":\"password123\""));
        assertFalse(loginBody.get().contains("apiKey"));
        assertFalse(loginBody.get().contains("baseUrl"));
    }

    @Test
    void tokenInterceptorSendsBearerHeaderForEveryClient() {
        SdkClientFactory factory = SdkClientFactory.builder().baseUrl(base).token("jwt-token").buildFactory();
        CreditVo vo = factory.build(ICreditClient.class).credit();
        assertEquals(0, new BigDecimal("10.5").compareTo(vo.creditsBalance));
        assertEquals(Boolean.FALSE, vo.unlimited);
        assertEquals("Bearer jwt-token", authHeader.get());
        factory.build(IModelClient.class).models();
        assertEquals("Bearer jwt-token", authHeader.get());
    }

    @Test
    void modelsUnwrapTypedProjections() {
        ModelProjectionListVo list = SdkClientFactory.builder().baseUrl(base).token("jwt-token")
                .build(IModelClient.class).models();
        assertEquals(1, list.models.size());
        ModelProjectionVo m = list.models.get(0);
        assertEquals("public-model", m.code);
        assertEquals("Public", m.displayName);
        assertEquals(Boolean.TRUE, m.free);
        assertEquals(Boolean.TRUE, m.supportsImage);
        assertEquals(Boolean.FALSE, m.supportsTool);
        assertEquals(1, m.tags.size());
    }

    @Test
    void apiKeyInfoAndResetUnwrapTypedVos() {
        SdkClientFactory factory = SdkClientFactory.builder().baseUrl(base).token("jwt-token").buildFactory();
        IApiKeyClient client = factory.build(IApiKeyClient.class);
        ApiKeyVo info = client.apiKeyInfo();
        assertEquals(Long.valueOf(9), info.id);
        assertEquals("sk-ab", info.keyPrefix);
        assertEquals("ACTIVE", info.status);
        assertEquals("sk-reset", client.resetApiKey().apiKey);
    }

    @Test
    void httpUnauthorizedMapsToSdkException401() {
        rejectCredit.set(true);
        SdkClientFactory factory = SdkClientFactory.builder().baseUrl(base).token("jwt-token").buildFactory();
        SdkException e = assertThrows(SdkException.class, () -> factory.build(ICreditClient.class).credit());
        assertEquals(Integer.valueOf(401), e.getCode());
        assertTrue(e.isUnauthorized());
    }

    @Test
    void connectionFailureThrowsSdkException() {
        ICreditClient client = SdkClientFactory.builder().baseUrl("http://127.0.0.1:1").connectTimeout(1)
                .build(ICreditClient.class);
        SdkException e = assertThrows(SdkException.class, () -> client.credit());
        assertFalse(e.isUnauthorized());
        assertTrue(e.getMessage().contains("无法连接"));
    }

    @Test
    void blankBaseUrlIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> SdkClientFactory.builder().build(IAuthClient.class));
    }

    @Test
    void unsupportedClientInterfaceIsRejected() {
        SdkClientFactory factory = SdkClientFactory.builder().baseUrl(base).buildFactory();
        assertThrows(IllegalArgumentException.class, () -> factory.build(Runnable.class));
    }

    @Test
    void businessFailurePropagatesPlatformCodeAndMessage() throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext(
                "/open/v1/auth/login",
                e -> respond(e, 200, "{\"code\":500,\"msg\":\"账号已被禁用\"}"));
        s.start();
        try {
            IAuthClient client = SdkClientFactory.builder()
                    .baseUrl("http://127.0.0.1:" + s.getAddress().getPort())
                    .build(IAuthClient.class);
            SdkException e = assertThrows(SdkException.class, () -> client.login("alice", "x"));
            assertEquals(Integer.valueOf(500), e.getCode());
            assertEquals("账号已被禁用", e.getMessage());
        } finally {
            s.stop(0);
        }
    }
}
