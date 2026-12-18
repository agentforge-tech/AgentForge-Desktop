package cloud.changlu.agentforge.desktop.modules.account;

import cloud.changlu.agentforge.desktop.config.DesktopProperties;
import cloud.changlu.agentforge.desktop.modules.account.context.AccountTokenContext;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountLoginReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.vo.AccountStatusVo;
import cloud.changlu.agentforge.desktop.modules.account.service.AccountUnauthorizedException;
import cloud.changlu.agentforge.desktop.modules.account.service.impl.AccountServiceImpl;
import cloud.changlu.agentforge.desktop.modules.model.controller.ModelConfigController;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelSource;
import cloud.changlu.agentforge.desktop.modules.model.service.ModelConfigService;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore;
import cloud.changlu.agentforge.model.registry.enums.LlmEnum;

import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountServiceTest {
    @TempDir Path temp;
    HttpServer server;
    AccountServiceImpl account;
    DesktopProperties props;
    ObjectMapper json = new ObjectMapper();
    String base;
    AtomicInteger calls;
    AtomicBoolean rejectCredit;
    AtomicReference<String> loginBody;

    @BeforeEach
    void setup() throws Exception {
        props = new DesktopProperties();
        props.setRootDir(temp.toString());
        props.getAccount().setPlatformEnabled(true);
        calls = new AtomicInteger();
        rejectCredit = new AtomicBoolean();
        loginBody = new AtomicReference<String>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/open/v1/",
                e -> {
                    calls.incrementAndGet();
                    String path = e.getRequestURI().getPath();
                    if (rejectCredit.get() && path.endsWith("/credit")) {
                        e.sendResponseHeaders(401, -1);
                        e.close();
                        return;
                    }
                    String data = "{}";
                    if (path.endsWith("/login")) {
                        loginBody.set(new String(read(e.getRequestBody()), StandardCharsets.UTF_8));
                        data =
                                "{\"token\":\"control-jwt\",\"expiresIn\":86400,\"user\":{\"id\":1,\"username\":\"alice\"}}";
                    } else if (path.endsWith("/models"))
                        data =
                                "{\"models\":[{\"modelId\":42,\"code\":\"public-model\",\"displayName\":\"Public\",\"free\":false,\"priceLabel\":\"0.29x\",\"supportsImage\":true,\"supportsTool\":true,\"tags\":[\"推荐\"]}]}";
                    else if (path.endsWith("/credit"))
                        data = "{\"creditsBalance\":10.5000,\"unlimited\":false}";
                    else if (path.endsWith("/reset")) data = "{\"apiKey\":\"sk-reset-user-key\"}";
                    byte[] out =
                            ("{\"code\":200,\"data\":" + data + "}")
                                    .getBytes(StandardCharsets.UTF_8);
                    e.getResponseHeaders().set("Content-Type", "application/json");
                    e.sendResponseHeaders(200, out.length);
                    e.getResponseBody().write(out);
                    e.close();
                });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        props.getAccount().setPlatformBaseUrl(base);
        account = new AccountServiceImpl(props, json);
    }

    static byte[] read(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[1024];
        for (int n; (n = in.read(b)) != -1; ) out.write(b, 0, n);
        return out.toByteArray();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    AccountLoginReq credentials() {
        AccountLoginReq r = new AccountLoginReq();
        r.username = "alice";
        r.password = "password123";
        r.apiKey = "sk-user-key";
        return r;
    }

    @Test
    void platformSwitchAndRootUrlComeFromServerConfig() {
        DesktopProperties local = new DesktopProperties();
        local.setRootDir(temp.resolve("pure-local").toString());
        local.getAccount().setPlatformEnabled(false);
        local.getAccount().setPlatformBaseUrl("");
        AccountServiceImpl fresh = new AccountServiceImpl(local, json);
        assertEquals(Boolean.FALSE, fresh.platformConfig().enabled);
        assertThrows(IllegalArgumentException.class, () -> fresh.login(credentials()));
        assertTrue(fresh.models().isEmpty());
        assertFalse(fresh.status().loggedIn);
        local.getAccount().setPlatformEnabled(true);
        assertEquals(Boolean.TRUE, fresh.platformConfig().enabled);
        assertEquals(
                "请配置有效的后台根地址",
                assertThrows(IllegalArgumentException.class, () -> fresh.login(credentials()))
                        .getMessage());
        local.getAccount().setPlatformBaseUrl(base + "/");
        AccountStatusVo login = fresh.login(credentials());
        assertTrue(login.loggedIn);
        assertEquals("control-jwt", login.token);
        assertEquals(Long.valueOf(86400L), login.expiresIn);
    }

    @Test
    void encryptedSessionRestoresWithoutLeakingSecrets() throws Exception {
        AccountStatusVo info = account.login(credentials());
        assertTrue(info.loggedIn);
        assertEquals("control-jwt", info.token);
        assertFalse(json.writeValueAsString(info.user).contains("sk-user-key"));
        String plain =
                new String(
                        Files.readAllBytes(temp.resolve("account/session.enc")),
                        StandardCharsets.ISO_8859_1);
        assertFalse(plain.contains("sk-user-key"));
        assertFalse(plain.contains("control-jwt"));
        assertEquals("sk-user-key", account.apiKey());
        AccountServiceImpl restored = new AccountServiceImpl(props, json);
        assertTrue(restored.models().isEmpty());
        AccountTokenContext.set("control-jwt");
        try {
            assertTrue(restored.status().loggedIn);
        } finally {
            AccountTokenContext.clear();
        }
        assertFalse(restored.status().loggedIn);
        assertEquals("sk-user-key", restored.apiKey());
        AccountTokenContext.set("control-jwt");
        try {
            assertEquals(ModelSource.PLATFORM, restored.models().get(0).source);
            assertEquals(LlmEnum.OPENAI.getCode(), restored.models().get(0).provider);
        } finally {
            AccountTokenContext.clear();
        }
        assertFalse(loginBody.get().contains("apiKey"));
        assertFalse(loginBody.get().contains("baseUrl"));
    }

    @Test
    void projectionIsStableAndNeverPersistedIntoLocalModels() throws Exception {
        account.login(credentials());
        AccountTokenContext.set("control-jwt");
        try {
            DesktopConfigStore store = new DesktopConfigStore(props, json);
            ReflectionTestUtils.setField(store, "accountService", account);
            store.init();
            Path local = props.modelsPath();
            String before = new String(Files.readAllBytes(local), StandardCharsets.UTF_8);
            long id = AccountServiceImpl.modelId("public-model");
            assertTrue(id < 0 && id > -(1L << 53));
            assertNotNull(store.findModel(id));
            assertEquals(42L, store.findModel(id).platformModelConfig.modelId);
            assertTrue(store.findModel(id).platformModelConfig.supportsTool);
            assertEquals("sk-user-key", store.effectiveApiKey(store.findModel(id)));
            assertEquals("", store.findModel(id).apiKey);
            assertTrue(store.listModels().size() > store.listModels(false).size());
            assertEquals(before, new String(Files.readAllBytes(local), StandardCharsets.UTF_8));
            assertThrows(IllegalArgumentException.class, () -> store.deleteModel(id));
            DesktopConfigStore.ModelConfig request = new DesktopConfigStore.ModelConfig();
            request.id = id;
            assertThrows(IllegalArgumentException.class, () -> store.upsertModel(request));
            account.logout();
            assertNull(store.findModel(id));
        } finally {
            AccountTokenContext.clear();
        }
        assertFalse(Files.exists(temp.resolve("account/session.enc")));
    }

    @Test
    void resetOnlyWhenExplicitlyRequestedAndLogoutClearsKey() {
        account.login(credentials());
        assertEquals("sk-user-key", account.apiKey());
        AccountTokenContext.set("control-jwt");
        try {
            account.resetKey();
        } finally {
            AccountTokenContext.clear();
        }
        assertEquals("sk-reset-user-key", account.apiKey());
        account.logout();
        assertThrows(IllegalArgumentException.class, () -> account.apiKey());
        assertFalse(account.status().loggedIn);
    }

    @Test
    void reloadsModelsOnEveryCallAndKeepsKeyWhenBackendRejectsExpiredLogin() {
        account.login(credentials());
        AccountTokenContext.set("control-jwt");
        try {
            assertFalse(account.models().isEmpty());
            int afterModelFetch = calls.get();
            assertFalse(account.models().isEmpty());
            // 不做本地时间缓存：每次调用都向平台拉取最新模型列表。
            assertEquals(afterModelFetch + 1, calls.get());

            rejectCredit.set(true);
            assertThrows(AccountUnauthorizedException.class, account::credit);
            assertFalse(account.status().loggedIn);
            assertTrue(account.models().isEmpty());

            rejectCredit.set(false);
            AccountLoginReq relogin = credentials();
            relogin.apiKey = null;
            assertTrue(account.login(relogin).loggedIn);
            assertEquals("sk-user-key", account.apiKey());
            assertFalse(account.models().isEmpty());
        } finally {
            AccountTokenContext.clear();
        }
    }

    @Test
    void modelSettingsAndWorkbenchUseSeparateLists() throws Exception {
        account.login(credentials());
        AccountTokenContext.set("control-jwt");
        DesktopConfigStore store = new DesktopConfigStore(props, json);
        ReflectionTestUtils.setField(store, "accountService", account);
        store.init();
        DesktopConfigStore.ModelConfig local = new DesktopConfigStore.ModelConfig();
        local.name = "Local";
        local.modelName = "local-model";
        local.provider = 1;
        local = store.upsertModel(local);
        MockMvc mvc =
                MockMvcBuilders.standaloneSetup(
                                new ModelConfigController(new ModelConfigService(store, null)))
                        .build();
        int before = calls.get();
        String settings =
                mvc.perform(get("/api/model-config/list").param("includePlatform", "true"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode localOption = json.readTree(settings).get(0);
        assertEquals(1, json.readTree(settings).size());
        assertEquals("local-model", localOption.path("modelName").asText());
        assertEquals("LOCAL", localOption.path("source").asText());
        assertEquals(local.id.longValue(), localOption.path("id").asLong());
        assertEquals(before, calls.get());
        String workbench =
                mvc.perform(get("/api/model-config/workbench-options"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode options = json.readTree(workbench);
        assertEquals(2, options.size());
        JsonNode option = options.get(1);
        assertEquals("public-model", option.path("modelName").asText());
        assertEquals("PLATFORM", option.path("source").asText());
        assertEquals("0.29x", option.path("priceLabel").asText());
        assertFalse(option.has("platformModelConfig"));
        assertFalse(option.has("modelId"));
        assertFalse(option.has("platformCode"));
        assertFalse(option.has("free"));
        assertFalse(option.has("tags"));
        assertEquals(AccountServiceImpl.modelId("public-model"), option.path("id").asLong());
        assertEquals(before + 1, calls.get());
        AccountTokenContext.clear();
    }

    @Test
    void loadsLegacyLocalModelWithFlatPlatformFields() throws Exception {
        DesktopConfigStore store = new DesktopConfigStore(props, json);
        store.init();
        Files.write(
                props.modelsPath(),
                ("{\"models\":[{\"id\":7,\"source\":\"LOCAL\",\"modelName\":\"local\","
                                + "\"platformCode\":null,\"priceLabel\":null,\"free\":null,\"supportsTool\":null,\"tags\":null}]}")
                        .getBytes(StandardCharsets.UTF_8));
        assertTrue(store.reloadIfChanged());
        assertEquals(ModelSource.LOCAL, store.findModel(7L).source);
        assertNull(store.findModel(7L).platformModelConfig);
    }
}
