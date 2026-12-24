package com.agentforge.backend.regression;

import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayGroupDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayReservation;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayUsageDto;
import com.agentforge.backend.modules.gateway.domain.enums.GroupRouteStrategy;
import com.agentforge.backend.modules.gateway.route.ChannelHealthRegistry;
import com.agentforge.backend.modules.gateway.route.ChannelSelector;
import com.agentforge.backend.modules.gateway.route.InMemorySessionAffinityStore;
import com.agentforge.backend.modules.gateway.route.RouteContext;
import com.agentforge.backend.modules.gateway.route.RouteDecision;
import com.agentforge.backend.modules.gateway.service.GatewayService;
import com.agentforge.backend.modules.gateway.service.IGatewayBillingService;
import com.agentforge.backend.modules.gateway.service.IGatewayModelService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 验证多渠道路由：只带 Key + model 的反复请求应稳定命中同一渠道。 */
class GatewayRoutingRegressionTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void sameKeyAndModelStaysOnSameChannelWithoutSessionSignals() {
        ChannelSelector selector =
                new ChannelSelector(
                        new InMemorySessionAffinityStore(), new ChannelHealthRegistry());
        RouteContext ctx =
                new RouteContext(1001L, 1L, "local-model", GroupRouteStrategy.CACHE_STICKY, null, null, null);

        RouteDecision first = selector.select(ctx, routes(null), Collections.<Long>emptySet());
        for (int i = 0; i < 100; i++) {
            RouteDecision next =
                    selector.select(ctx, routes(null), Collections.<Long>emptySet());
            assertEquals(RouteDecision.STICKY_HIT, next.getReason());
            assertEquals(first.getChannel().getId(), next.getChannel().getId());
        }
    }

    @Test
    void differentModelsHaveIndependentAffinityKeys() {
        ChannelSelector selector =
                new ChannelSelector(
                        new InMemorySessionAffinityStore(), new ChannelHealthRegistry());
        RouteDecision modelA =
                selector.select(
                        new RouteContext(1001L, 1L, "model-a", GroupRouteStrategy.CACHE_STICKY, null, null, null),
                        routes(null),
                        Collections.<Long>emptySet());
        RouteDecision modelB =
                selector.select(
                        new RouteContext(1001L, 1L, "model-b", GroupRouteStrategy.CACHE_STICKY, null, null, null),
                        routes(null),
                        Collections.<Long>emptySet());

        assertNotEquals(modelA.getAffinityKey(), modelB.getAffinityKey());
    }

    @Test
    void failureRemovesBindingAndSwitchesToAnotherHealthyChannel() {
        ChannelSelector selector =
                new ChannelSelector(
                        new InMemorySessionAffinityStore(), new ChannelHealthRegistry());
        RouteContext ctx =
                new RouteContext(1001L, 1L, "local-model", GroupRouteStrategy.CACHE_STICKY, null, null, null);

        RouteDecision first = selector.select(ctx, routes(null), Collections.<Long>emptySet());
        selector.onFailure(ctx, first, "RATE_LIMITED", false);
        Long failedId = first.getChannel().getId();

        RouteDecision second =
                selector.select(
                        ctx,
                        routes(null),
                        new HashSet<Long>(Collections.singletonList(failedId)));
        assertNotEquals(failedId, second.getChannel().getId());

        RouteDecision third = selector.select(ctx, routes(null), Collections.<Long>emptySet());
        assertNotEquals(failedId, third.getChannel().getId());
    }

    @Test
    void gatewayRoutesRepeatedKeyOnlyRequestsToTheSameUpstreamServer() throws Exception {
        AtomicInteger server1Hits = new AtomicInteger();
        AtomicInteger server2Hits = new AtomicInteger();
        HttpServer server1 = startServer(server1Hits);
        HttpServer server2 = startServer(server2Hits);
        try {
            GatewayService gateway = new GatewayService();
            IGatewayModelService models = mock(IGatewayModelService.class);
            IGatewayBillingService billing = mock(IGatewayBillingService.class);
            ReflectionTestUtils.setField(gateway, "json", JSON);
            ReflectionTestUtils.setField(gateway, "modelService", models);
            ReflectionTestUtils.setField(gateway, "billingService", billing);
            ReflectionTestUtils.setField(
                    gateway,
                    "channelSelector",
                    new ChannelSelector(
                            new InMemorySessionAffinityStore(), new ChannelHealthRegistry()));

            GatewayModelDto model = new GatewayModelDto();
            model.setId(10L);
            model.setGroupId(1L);
            model.setCode("local-model");
            GatewayGroupDto group = new GatewayGroupDto();
            group.setId(1L);
            group.setStrategy(GroupRouteStrategy.CACHE_STICKY.getCode());
            GatewayChannelDto c1 = channel(101L, 10, 1, server1);
            GatewayChannelDto c2 = channel(102L, 10, 1, server2);

            when(models.findActive("local-model")).thenReturn(model);
            when(models.group(1L)).thenReturn(group);
            when(models.routes(model)).thenReturn(Arrays.asList(c1, c2));
            when(models.decryptChannelKey(anyString())).thenReturn("test-key");
            when(billing.credits(anyLong(), eq(model))).thenReturn(BigDecimal.ONE);
            when(billing.reserve(eq(1001L), any(BigDecimal.class), eq(false)))
                    .thenReturn(new GatewayReservation(1001L, BigDecimal.ONE, false));
            when(billing.metering(eq(model), any(), anyInt(), anyInt()))
                    .thenReturn(new GatewayUsageDto());
            when(billing.settle(any(GatewayReservation.class), any(GatewayUsageDto.class)))
                    .thenReturn(true);

            for (int i = 0; i < 5; i++) {
                ObjectNode request =
                        JSON.createObjectNode().put("model", "local-model").put("stream", false);
                request.putArray("messages").addObject().put("role", "user").put("content", "hi");
                MockHttpServletRequest servletRequest =
                        new MockHttpServletRequest("POST", "/v1/chat/completions");
                MockHttpServletResponse response = new MockHttpServletResponse();
                gateway.chat(1001L, request, servletRequest, response);
                assertEquals(200, response.getStatus());
            }

            assertTrue(
                    (server1Hits.get() == 5 && server2Hits.get() == 0)
                            || (server1Hits.get() == 0 && server2Hits.get() == 5),
                    "expected all requests on one channel, actual server1="
                            + server1Hits.get()
                            + " server2="
                            + server2Hits.get());
        } finally {
            server1.stop(0);
            server2.stop(0);
        }
    }

    /**
     * 熔断冷却可配置：gateway.channel-cooldown-ms=0 表示失败不熔断，
     * 避免单渠道分组因请求级失败把整组打成「暂无可用渠道」。
     */
    @Test
    void zeroCooldownDisablesCircuitBreaker() {
        ChannelHealthRegistry health = new ChannelHealthRegistry();
        ChannelSelector selector =
                new ChannelSelector(new InMemorySessionAffinityStore(), health);
        ReflectionTestUtils.setField(selector, "platformConfig", config("0"));
        RouteContext ctx =
                new RouteContext(
                        1001L, 1L, "local-model", GroupRouteStrategy.PRIORITY, null, null, null);

        RouteDecision decision = selector.select(ctx, routes(null), Collections.<Long>emptySet());
        Long channelId = decision.getChannel().getId();
        selector.onFailure(ctx, decision, "UPSTREAM_UNAVAILABLE", false);

        assertTrue(health.isAvailable(channelId), "冷却为 0 时渠道不应被置为不可用");
    }

    /** 未注入配置时保持默认冷却（30s）：失败渠道应被熔断，避免持续打故障渠道。 */
    @Test
    void defaultCooldownCircuitsFailedChannel() {
        ChannelHealthRegistry health = new ChannelHealthRegistry();
        ChannelSelector selector =
                new ChannelSelector(new InMemorySessionAffinityStore(), health);
        RouteContext ctx =
                new RouteContext(
                        1001L, 1L, "local-model", GroupRouteStrategy.PRIORITY, null, null, null);

        RouteDecision decision = selector.select(ctx, routes(null), Collections.<Long>emptySet());
        Long channelId = decision.getChannel().getId();
        selector.onFailure(ctx, decision, "UPSTREAM_UNAVAILABLE", false);

        assertFalse(health.isAvailable(channelId), "默认应冷却 30 秒");
    }

    /** 自定义冷却时长生效：负值与非法值回退默认，不应导致渠道永久不可用。 */
    @Test
    void customAndInvalidCooldownFallBackToDefault() {
        ChannelHealthRegistry health = new ChannelHealthRegistry();
        ChannelSelector selector =
                new ChannelSelector(new InMemorySessionAffinityStore(), health);
        RouteContext ctx =
                new RouteContext(
                        1001L, 1L, "local-model", GroupRouteStrategy.PRIORITY, null, null, null);
        ReflectionTestUtils.setField(selector, "platformConfig", config("not-a-number"));

        RouteDecision decision = selector.select(ctx, routes(null), Collections.<Long>emptySet());
        Long channelId = decision.getChannel().getId();
        selector.onFailure(ctx, decision, "UPSTREAM_UNAVAILABLE", false);

        assertFalse(health.isAvailable(channelId), "非法配置应回退默认冷却并熔断");
    }

    /** 配置类错误即使冷却开启也不熔断：密钥/模型名问题必须暴露出来而不是变成容量问题。 */
    @Test
    void configurationErrorNeverCircuitsChannel() {
        ChannelHealthRegistry health = new ChannelHealthRegistry();
        ChannelSelector selector =
                new ChannelSelector(new InMemorySessionAffinityStore(), health);
        ReflectionTestUtils.setField(selector, "platformConfig", config("30000"));
        RouteContext ctx =
                new RouteContext(
                        1001L, 1L, "local-model", GroupRouteStrategy.PRIORITY, null, null, null);

        RouteDecision decision = selector.select(ctx, routes(null), Collections.<Long>emptySet());
        Long channelId = decision.getChannel().getId();
        selector.onFailure(ctx, decision, "AUTHENTICATION_FAILED", true);

        assertTrue(health.isAvailable(channelId), "配置类错误不参与熔断");
    }

    /** 构造仅提供指定冷却值的平台配置桩。 */
    private static com.agentforge.backend.common.config.IPlatformConfig config(String cooldown) {
        return new com.agentforge.backend.common.config.IPlatformConfig() {
            @Override
            public String get(String key, String def) {
                return "gateway.channel-cooldown-ms".equals(key) ? cooldown : def;
            }

            @Override
            public java.math.BigDecimal getDecimal(String key, java.math.BigDecimal def) {
                return def;
            }

            @Override
            public int getInt(String key, int def) {
                return def;
            }

            @Override
            public boolean getBool(String key, boolean def) {
                return def;
            }
        };
    }

    private static GatewayChannelDto channel(
            long id, int priority, int weight, HttpServer server) {
        GatewayChannelDto channel = new GatewayChannelDto();
        channel.setId(id);
        channel.setGroupId(1L);
        channel.setPriority(priority);
        channel.setWeight(weight);
        channel.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        channel.setProtocol("OPENAI");
        channel.setUpstreamModelName("local-model-upstream");
        channel.setApiKeyCipher("cipher");
        channel.setTimeoutMs(3000);
        return channel;
    }

    private static java.util.List<GatewayChannelDto> routes(HttpServer ignored) {
        GatewayChannelDto c1 = new GatewayChannelDto();
        c1.setId(101L);
        c1.setGroupId(1L);
        c1.setPriority(10);
        c1.setWeight(7);
        GatewayChannelDto c2 = new GatewayChannelDto();
        c2.setId(102L);
        c2.setGroupId(1L);
        c2.setPriority(10);
        c2.setWeight(3);
        GatewayChannelDto c3 = new GatewayChannelDto();
        c3.setId(103L);
        c3.setGroupId(1L);
        c3.setPriority(20);
        c3.setWeight(1);
        return Arrays.asList(c1, c2, c3);
    }

    private static HttpServer startServer(AtomicInteger hits) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] body =
                "{\"id\":\"chatcmpl-local\",\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}"
                        .getBytes(StandardCharsets.UTF_8);
        server.createContext(
                "/v1/chat/completions",
                exchange -> {
                    hits.incrementAndGet();
                    exchange.sendResponseHeaders(200, body.length);
                    try (java.io.OutputStream out = exchange.getResponseBody()) {
                        out.write(body);
                    }
                });
        server.start();
        return server;
    }
}
