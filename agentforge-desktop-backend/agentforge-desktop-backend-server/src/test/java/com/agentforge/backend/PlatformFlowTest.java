package com.agentforge.backend;

import static com.agentforge.backend.common.platform.Values.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.agentforge.backend.common.platform.*;
import com.agentforge.backend.modules.apikey.service.ApiKeyService;
import com.agentforge.backend.modules.auth.service.AuthService;
import com.agentforge.backend.modules.channel.service.*;
import com.agentforge.backend.modules.credit.service.CreditService;
import com.agentforge.backend.modules.gateway.service.*;
import com.agentforge.backend.modules.group.service.GroupService;
import com.agentforge.backend.modules.model.service.ModelService;
import com.agentforge.backend.modules.user.service.UserService;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;

import java.math.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

@SpringBootTest(
        properties = {
            "spring.datasource.driver-class-name=org.h2.Driver",
            "spring.datasource.url=jdbc:h2:mem:platform;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "spring.sql.init.mode=always",
            "spring.sql.init.data-locations=classpath:test-functions.sql",
            "spring.sql.init.schema-locations=classpath:increment/1.0/20261210140000_user_model_credit.sql",
            "mybatis-plus.mapper-locations=classpath*:com/agentforge/backend/modules/*/mapper/*.xml",
            "platform.master-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "platform.jwt-secret=test-secret-with-at-least-32-characters",
            "platform.admin-username=",
            "platform.admin-password="
        })
@AutoConfigureMockMvc
class PlatformFlowTest {
    @Autowired UserService users;
    @Autowired AuthService auth;
    @Autowired ApiKeyService keys;
    @Autowired CreditService credits;
    @Autowired GroupService groups;
    @Autowired ChannelService channels;
    @Autowired ChannelMappingService mappings;
    @Autowired ModelService models;
    @Autowired BillingService billing;
    @Autowired RecordStore store;
    @Autowired Secrets secrets;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    HttpServer upstream;
    long uid, gid, cid, mid;
    String key, token, adminToken;
    AtomicInteger calls;
    AtomicReference<String> upstreamBody;
    AtomicReference<String> upstreamAuth;
    String responseBody;
    int responseStatus;
    boolean sse;

    @BeforeEach
    void setup() throws Exception {
        for (String t :
                List.of(
                        "af_credit_record",
                        "af_usage_log",
                        "af_channel_model",
                        "af_api_key",
                        "af_user_credit",
                        "af_channel",
                        "af_model",
                        "af_group",
                        "af_user")) db.update("DELETE FROM " + t);
        Map<String, Object> u =
                users.save(
                        row("username", "alice", "password", "password123", "initial_credits", 10));
        uid = num(u.get("id"));
        key = text(u, "apiKey");
        token =
                text(
                        auth.login(row("username", "alice", "password", "password123"), false),
                        "token");
        users.bootstrap("admin", "password123");
        adminToken =
                text(
                        auth.login(row("username", "admin", "password", "password123"), true),
                        "token");
        calls = new AtomicInteger();
        upstreamBody = new AtomicReference<>();
        upstreamAuth = new AtomicReference<>();
        responseStatus = 200;
        sse = false;
        responseBody =
                "{\"id\":\"upstream-id\",\"model\":\"secret-upstream-name\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"hello\"},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":5200,\"completion_tokens\":0}}";
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext(
                "/v1/",
                exchange -> {
                    calls.incrementAndGet();
                    upstreamBody.set(
                            new String(
                                    exchange.getRequestBody().readAllBytes(),
                                    StandardCharsets.UTF_8));
                    upstreamAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
                    byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders()
                            .set("Content-Type", sse ? "text/event-stream" : "application/json");
                    exchange.sendResponseHeaders(responseStatus, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        upstream.start();
        gid = num(groups.save(row("name", "primary", "strategy", 2)).get("id"));
        mid =
                num(
                        models.save(
                                        row(
                                                "group_id",
                                                gid,
                                                "code",
                                                "public-model",
                                                "display_name",
                                                "Public",
                                                "credit_multiplier",
                                                1,
                                                "cache_ratio",
                                                1))
                                .get("id"));
        cid =
                num(
                        channels.save(
                                        row(
                                                "group_id",
                                                gid,
                                                "name",
                                                "upstream",
                                                "provider",
                                                "test",
                                                "protocol",
                                                "OPENAI",
                                                "base_url",
                                                "http://127.0.0.1:"
                                                        + upstream.getAddress().getPort()
                                                        + "/v1",
                                                "api_key",
                                                "secret-channel-key"))
                                .get("id"));
        mappings.save(
                row(
                        "channel_id",
                        cid,
                        "model_code",
                        "public-model",
                        "upstream_model_name",
                        "secret-upstream-name",
                        "enabled",
                        1));
    }

    @AfterEach
    void stop() {
        upstream.stop(0);
    }

    JsonNode call(String path, String bearer, String body) throws Exception {
        var request =
                body == null ? get(path) : post(path).contentType("application/json").content(body);
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        return json.readTree(mvc.perform(request).andReturn().getResponse().getContentAsString());
    }

    String chat(boolean stream) {
        return "{\"model\":\"public-model\",\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}],\"stream\":"
                + stream
                + ",\"max_tokens\":5}";
    }

    BigDecimal balance() {
        return dec(credits.credit(uid).get("creditsBalance"));
    }

    @Test
    void authBoundariesAndImmediateRevocation() throws Exception {
        assertEquals(401, call("/admin/api/user/list", null, null).path("code").asInt());
        assertEquals(403, call("/admin/api/user/list", token, null).path("code").asInt());
        assertEquals(200, call("/admin/api/user/list", adminToken, null).path("code").asInt());
        String next = keys.resetKey(uid);
        assertThrows(PlatformException.class, () -> auth.keyUser("Bearer " + key));
        assertEquals(uid, auth.keyUser("Bearer " + next));
        users.resetPassword(uid, "newpassword123");
        assertThrows(PlatformException.class, () -> auth.authenticate("Bearer " + token, false));
        String fresh =
                text(
                        auth.login(row("username", "alice", "password", "newpassword123"), false),
                        "token");
        users.save(row("id", uid, "username", "alice", "status", "DISABLED"));
        assertThrows(PlatformException.class, () -> auth.authenticate("Bearer " + fresh, false));
        assertThrows(PlatformException.class, () -> auth.keyUser("Bearer " + next));
    }

    @Test
    void adminCrudEndpointsAndNoSecrets() throws Exception {
        JsonNode saved =
                call(
                        "/admin/api/user/upsert",
                        adminToken,
                        "{\"username\":\"bob\",\"password\":\"password123\"}");
        assertEquals(200, saved.path("code").asInt());
        assertTrue(saved.path("data").has("apiKey"));
        String payload = call("/admin/api/user/list", adminToken, null).toString();
        assertFalse(payload.contains("password_hash"));
        assertFalse(payload.contains("key_hash"));
        String channel = call("/admin/api/channel/list", adminToken, null).toString();
        assertFalse(channel.contains("api_key_cipher"));
        assertFalse(channel.contains("secret-channel-key"));
        assertEquals(
                200,
                call(
                                "/admin/api/user/" + uid + "/credit-add",
                                adminToken,
                                "{\"credits\":2,\"source\":\"ADMIN\"}")
                        .path("code")
                        .asInt());
        assertEquals(0, balance().compareTo(new BigDecimal("12")));
    }

    @Test
    void mappingMustBelongToSameGroupAndProjectionNeedsLiveRoute() throws Exception {
        long other = num(groups.save(row("name", "other")).get("id"));
        long m2 =
                num(
                        models.save(
                                        row(
                                                "group_id",
                                                other,
                                                "code",
                                                "other",
                                                "display_name",
                                                "Other"))
                                .get("id"));
        assertThrows(
                PlatformException.class,
                () ->
                        mappings.save(
                                row(
                                        "channel_id",
                                        cid,
                                        "model_code",
                                        "other",
                                        "upstream_model_name",
                                        "x")));
        JsonNode projection = call("/open/v1/desktop/models", token, null);
        assertEquals(1, projection.path("data").path("models").size());
        String view = projection.toString();
        for (String field :
                List.of(
                        "base_url",
                        "baseUrl",
                        "apiKey",
                        "upstream_model_name",
                        "secret-upstream-name")) assertFalse(view.contains(field));
        channels.delete(cid);
        assertTrue(models.projections().isEmpty());
    }

    @Test
    void nonStreamingUsesMappedModelAndChargesOnce() throws Exception {
        JsonNode result = call("/v1/chat/completions", key, chat(false));
        assertEquals("public-model", result.path("model").asText());
        assertEquals(
                "secret-upstream-name", json.readTree(upstreamBody.get()).path("model").asText());
        assertEquals("Bearer secret-channel-key", upstreamAuth.get());
        assertEquals(0, balance().compareTo(new BigDecimal("9")));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM af_usage_log", Integer.class));
        assertEquals(
                1,
                db.queryForObject(
                        "SELECT COUNT(*) FROM af_credit_record WHERE type='CONSUME'",
                        Integer.class));
    }

    @Test
    void quotaRejectsBeforeUpstreamAndErrorsRefund() throws Exception {
        db.update("UPDATE af_user_credit SET credits_balance=0 WHERE user_id=?", uid);
        JsonNode rejected = call("/v1/chat/completions", key, chat(false));
        assertEquals("QUOTA_EXHAUSTED", rejected.path("error").path("code").asText());
        assertEquals(0, calls.get());
        credits.addCredit(uid, row("credits", 10, "source", "ADMIN"));
        responseStatus = 500;
        responseBody = "secret-channel-key and internal endpoint";
        JsonNode error = call("/v1/chat/completions", key, chat(false));
        assertEquals("UPSTREAM_ERROR", error.path("error").path("code").asText());
        assertFalse(error.toString().contains("secret-channel-key"));
        assertEquals(0, balance().compareTo(BigDecimal.TEN));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM af_usage_log", Integer.class));
    }

    @Test
    void streamUsageAndIncompleteStreamRefund() throws Exception {
        sse = true;
        responseBody =
                "data:"
                    + " {\"model\":\"secret-upstream-name\",\"choices\":[{\"delta\":{\"content\":\"hi\"}}]}\n\n"
                    + "data:"
                    + " {\"choices\":[],\"usage\":{\"prompt_tokens\":5200,\"completion_tokens\":0}}\n\n"
                    + "data: [DONE]\n\n";
        String out =
                mvc.perform(
                                post("/v1/chat/completions")
                                        .header("Authorization", "Bearer " + key)
                                        .contentType("application/json")
                                        .content(chat(true)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertTrue(out.endsWith("data: [DONE]\n\n"));
        assertFalse(out.contains("secret-upstream-name"));
        assertTrue(
                json.readTree(upstreamBody.get())
                        .path("stream_options")
                        .path("include_usage")
                        .asBoolean());
        assertEquals(0, balance().compareTo(new BigDecimal("9")));
        responseBody = "data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}\n\n";
        String partial =
                mvc.perform(
                                post("/v1/chat/completions")
                                        .header("Authorization", "Bearer " + key)
                                        .contentType("application/json")
                                        .content(chat(true)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertFalse(partial.contains("[DONE]"));
        assertEquals(0, balance().compareTo(new BigDecimal("9")));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM af_usage_log", Integer.class));
    }

    @Test
    void freeAndUnlimitedStillProduceZeroCreditRecords() throws Exception {
        models.save(row("id", mid, "free", 1));
        call("/v1/chat/completions", key, chat(false));
        assertEquals(0, balance().compareTo(BigDecimal.TEN));
        assertEquals(
                0,
                dec(store.rows("af_credit_record", row("user_id", uid, "type", "CONSUME"))
                                .get(0)
                                .get("change_credits"))
                        .signum());
        models.save(row("id", mid, "free", 0));
        credits.unlimited(uid, true);
        call("/v1/chat/completions", key, chat(false));
        assertEquals(0, balance().compareTo(BigDecimal.TEN));
        Map<String, Object> usage = store.rows("af_usage_log", row("user_id", uid)).get(0);
        assertEquals(0, dec(usage.get("credits_charged")).signum());
        assertEquals(0, dec(usage.get("credits")).compareTo(BigDecimal.ONE));
    }

    @Test
    void concurrentReservationCannotOverspendAndSettlementIsIdempotent() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(8);
        List<Future<BillingService.Reservation>> pending = new ArrayList<>();
        for (int i = 0; i < 20; i++)
            pending.add(
                    workers.submit(
                            () -> {
                                try {
                                    return billing.reserve(uid, new BigDecimal("1"), false);
                                } catch (PlatformException e) {
                                    return null;
                                }
                            }));
        List<BillingService.Reservation> held = new ArrayList<>();
        for (var f : pending) {
            var r = f.get();
            if (r != null) held.add(r);
        }
        assertEquals(10, held.size());
        assertEquals(0, balance().signum());
        for (var r : held) billing.refund(r);
        assertEquals(0, balance().compareTo(BigDecimal.TEN));
        var r = billing.reserve(uid, BigDecimal.ONE, false);
        Map<String, Object> log =
                billing.metering(
                        store.required("af_model", mid),
                        row("prompt_tokens", 5200, "completion_tokens", 0),
                        0,
                        0);
        log.putAll(
                row(
                        "request_id",
                        "same-request",
                        "user_id",
                        uid,
                        "model_id",
                        mid,
                        "group_id",
                        gid,
                        "channel_id",
                        cid,
                        "model_code",
                        "public-model"));
        List<Future<Boolean>> settlements = new ArrayList<>();
        for (int i = 0; i < 10; i++)
            settlements.add(workers.submit(() -> billing.settle(r, new LinkedHashMap<>(log))));
        int committed = 0;
        for (var f : settlements) if (f.get()) committed++;
        workers.shutdownNow();
        assertEquals(1, committed);
        assertEquals(0, balance().compareTo(new BigDecimal("9")));
        assertEquals(
                1,
                db.queryForObject(
                        "SELECT COUNT(*) FROM af_credit_record WHERE request_id='same-request'",
                        Integer.class));
    }

    @Test
    void usageNormalizationCachesAndMultiplier() {
        Map<String, Object> model = store.required("af_model", mid);
        model.put("cache_ratio", new BigDecimal("0.5"));
        Map<String, Object> u =
                billing.metering(
                        model,
                        row(
                                "prompt_tokens",
                                100000,
                                "completion_tokens",
                                10000,
                                "prompt_tokens_details",
                                row("cached_tokens", 80000),
                                "completion_tokens_details",
                                row("reasoning_tokens", 2000)),
                        0,
                        0);
        assertEquals(70000L, u.get("billed_tokens"));
        assertEquals(new BigDecimal("13.4615"), u.get("credits"));
        assertEquals(110000L, u.get("total_tokens"));
        Map<String, Object> anthropic =
                billing.metering(
                        model,
                        row(
                                "input_tokens",
                                20000,
                                "cache_read_input_tokens",
                                80000,
                                "cache_creation_input_tokens",
                                1000,
                                "output_tokens",
                                10000),
                        0,
                        0);
        assertEquals(101000L, anthropic.get("input_tokens"));
        assertEquals(71000L, anthropic.get("billed_tokens"));
        assertEquals(1, billing.metering(model, null, 20, 10).get("estimated"));
    }

    @Test
    void anthropicConversionAndUsage() throws Exception {
        channels.save(row("id", cid, "protocol", "ANTHROPIC"));
        responseBody =
                "{\"type\":\"message\",\"content\":[{\"type\":\"tool_use\",\"id\":\"call-1\",\"name\":\"echo\",\"input\":{\"text\":\"hi\"}}],\"stop_reason\":\"tool_use\",\"usage\":{\"input_tokens\":5000,\"cache_read_input_tokens\":200,\"output_tokens\":0}}";
        JsonNode r = call("/v1/chat/completions", key, chat(false));
        assertEquals("tool_calls", r.path("choices").get(0).path("finish_reason").asText());
        assertEquals(
                "echo",
                r.path("choices")
                        .get(0)
                        .path("message")
                        .path("tool_calls")
                        .get(0)
                        .path("function")
                        .path("name")
                        .asText());
        assertEquals(0, balance().compareTo(new BigDecimal("9")));
        assertEquals(5200, r.path("usage").path("prompt_tokens").asInt());
        assertNull(upstreamAuth.get());
    }

    @Test
    void cryptoTamperAndInvalidKeys() {
        String cipher = secrets.encrypt("upstream-secret");
        assertFalse(cipher.contains("upstream-secret"));
        assertEquals("upstream-secret", secrets.decrypt(cipher));
        assertThrows(
                Exception.class,
                () -> secrets.decrypt(cipher.substring(0, cipher.length() - 4) + "AAAA"));
        String signed = secrets.token(uid, 0);
        assertEquals(String.valueOf(uid), secrets.verify(signed).get("sub"));
        assertThrows(PlatformException.class, () -> secrets.verify(signed + "x"));
        assertThrows(PlatformException.class, () -> auth.keyUser("Bearer random"));
    }

    @Test
    void dashboardFiltersDrilldownAndCsv() throws Exception {
        call("/v1/chat/completions", key, chat(false));
        JsonNode overview = call("/admin/api/dashboard/overview?userId=" + uid, adminToken, null);
        assertEquals(1, overview.path("data").path("requests").asInt());
        JsonNode trend =
                call(
                        "/admin/api/dashboard/trend?userId=" + uid + "&granularity=hour",
                        adminToken,
                        null);
        assertEquals(1, trend.path("data").size());
        assertTrue(trend.path("data").get(0).path("label").asText().matches("[0-9-]+ [0-9]+:00"));
        assertEquals(
                1, call("/admin/api/dashboard/top-users", adminToken, null).path("data").size());
        assertEquals(
                1, call("/admin/api/dashboard/top-models", adminToken, null).path("data").size());
        assertEquals(
                1, call("/admin/api/dashboard/channels", adminToken, null).path("data").size());
        assertEquals(
                1,
                call("/admin/api/usage/list?modelCode=public-model&userId=" + uid, adminToken, null)
                        .path("data")
                        .path("totalCount")
                        .asInt());
        assertEquals(
                0,
                call("/admin/api/usage/list?modelCode=missing", adminToken, null)
                        .path("data")
                        .path("totalCount")
                        .asInt());
        db.update("UPDATE af_user SET username='=FORMULA' WHERE id=?", uid);
        String csv =
                mvc.perform(
                                get("/admin/api/usage/export")
                                        .header("Authorization", "Bearer " + adminToken))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertTrue(csv.contains("' =FORMULA".replace(" ", "")));
        assertTrue(csv.contains("public-model"));
    }

    @Test
    void anthropicStreamingProducesOpenAiChunksAndUsage() throws Exception {
        channels.save(row("id", cid, "protocol", "ANTHROPIC"));
        sse = true;
        responseBody =
                "data:"
                    + " {\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":5000,\"cache_read_input_tokens\":200}}}\n\n"
                    + "data:"
                    + " {\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"tool_use\",\"id\":\"tool-1\",\"name\":\"echo\"}}\n\n"
                    + "data:"
                    + " {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"{}\"}}\n\n"
                    + "data:"
                    + " {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"tool_use\"},\"usage\":{\"output_tokens\":0}}\n\n"
                    + "data: {\"type\":\"message_stop\"}\n\n";
        ObjectNode req = (ObjectNode) json.readTree(chat(true));
        req.putObject("stream_options").put("include_usage", true);
        String out =
                mvc.perform(
                                post("/v1/chat/completions")
                                        .header("Authorization", "Bearer " + key)
                                        .contentType("application/json")
                                        .content(req.toString()))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertTrue(out.endsWith("data: [DONE]\n\n"));
        assertTrue(out.contains("tool_calls"));
        assertTrue(out.contains("cached_tokens"));
        assertEquals(0, balance().compareTo(new BigDecimal("9")));
    }

    @Test
    void mappingDeletionAllowsReconfigurationAndCreditRecordsAreFiltered() throws Exception {
        long mappingId =
                num(store.rows("af_channel_model", row("channel_id", cid)).get(0).get("id"));
        mvc.perform(
                        delete("/admin/api/channel-model/" + mappingId)
                                .header("Authorization", "Bearer " + adminToken))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isOk());
        assertTrue(store.rows("af_channel_model", row("channel_id", cid)).isEmpty());
        mappings.save(
                row(
                        "channel_id",
                        cid,
                        "model_code",
                        "public-model",
                        "upstream_model_name",
                        "renamed",
                        "enabled",
                        1));
        credits.addCredit(uid, row("credits", 2, "source", "PROMO"));
        assertEquals(
                1,
                call(
                                "/admin/api/user/" + uid + "/credit-record/list?source=PROMO",
                                adminToken,
                                null)
                        .path("data")
                        .path("totalCount")
                        .asInt());
        assertEquals(
                0,
                call(
                                "/admin/api/user/" + uid + "/credit-record/list?source=RECHARGE",
                                adminToken,
                                null)
                        .path("data")
                        .path("totalCount")
                        .asInt());
    }

    @Test
    void failedSettlementIsAtomicAndCallerCanRefund() {
        var reservation = billing.reserve(uid, BigDecimal.ONE, false);
        credits.record(
                uid, BigDecimal.ZERO, "CONSUME", "USAGE", "broken-transaction", "test fixture");
        Map<String, Object> usage =
                billing.metering(
                        store.required("af_model", mid),
                        row("prompt_tokens", 5200, "completion_tokens", 0),
                        0,
                        0);
        usage.putAll(
                row(
                        "request_id",
                        "broken-transaction",
                        "user_id",
                        uid,
                        "model_id",
                        mid,
                        "group_id",
                        gid,
                        "channel_id",
                        cid,
                        "model_code",
                        "public-model"));
        assertThrows(
                org.springframework.dao.DataIntegrityViolationException.class,
                () -> billing.settle(reservation, usage));
        assertNull(store.one("af_usage_log", row("request_id", "broken-transaction")));
        assertEquals(0, balance().compareTo(new BigDecimal("9")));
        billing.refund(reservation);
        assertEquals(0, balance().compareTo(BigDecimal.TEN));
    }

    @Test
    void malformedStreamBeforeFirstChunkReturnsJsonAndRefunds() throws Exception {
        sse = true;
        responseBody = "data: {malformed}\n\n";
        var result =
                mvc.perform(
                                post("/v1/chat/completions")
                                        .header("Authorization", "Bearer " + key)
                                        .contentType("application/json")
                                        .content(chat(true)))
                        .andReturn()
                        .getResponse();
        assertEquals(502, result.getStatus());
        assertTrue(result.getContentType().startsWith("application/json"));
        assertEquals(
                "UPSTREAM_ERROR",
                json.readTree(result.getContentAsString()).path("error").path("code").asText());
        assertEquals(0, balance().compareTo(BigDecimal.TEN));
    }
}
