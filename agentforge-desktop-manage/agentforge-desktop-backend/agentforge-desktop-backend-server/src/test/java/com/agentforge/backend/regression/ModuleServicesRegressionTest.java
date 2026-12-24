package com.agentforge.backend.regression;

import com.agentforge.backend.common.config.IPlatformConfig;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.common.platform.Secrets;
import com.agentforge.backend.config.PlatformErrors;
import com.agentforge.backend.modules.auth.service.impl.AuthServiceImpl;
import com.agentforge.backend.modules.credit.dao.UserCreditDao;
import com.agentforge.backend.modules.credit.domain.pojo.UserCreditPojo;
import com.agentforge.backend.modules.credit.service.ICreditService;
import com.agentforge.backend.modules.gateway.service.impl.GatewayBillingServiceImpl;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayGroupDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayUsageDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayReservation;
import com.agentforge.backend.modules.gateway.service.GatewayUpstreamException;
import com.agentforge.backend.modules.gateway.service.GatewayService;
import com.agentforge.backend.modules.gateway.service.IGatewayBillingService;
import com.agentforge.backend.modules.gateway.service.IGatewayModelService;
import com.agentforge.backend.modules.gateway.route.ChannelHealthRegistry;
import com.agentforge.backend.modules.gateway.upstream.UpstreamProtocol;
import com.agentforge.backend.modules.gateway.upstream.UpstreamProtocols;
import com.agentforge.backend.modules.gateway.domain.enums.GroupRouteStrategy;
import com.agentforge.backend.modules.gateway.route.ChannelSelector;
import com.agentforge.backend.modules.gateway.route.InMemorySessionAffinityStore;
import com.agentforge.backend.modules.gateway.service.impl.GatewayModelServiceImpl;
import com.agentforge.backend.modules.gateway.store.GatewayModelStoreImpl;
import com.agentforge.backend.modules.gateway.store.GatewayBillingStoreImpl;
import com.agentforge.backend.modules.gateway.controller.GatewayController;
import com.agentforge.backend.modules.channel.domain.dto.ChannelRouteDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;
import com.agentforge.backend.modules.group.service.IGroupService;
import com.agentforge.backend.modules.model.service.IModelService;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionVo;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionListVo;
import org.mockito.ArgumentCaptor;
import com.agentforge.backend.modules.group.dao.GroupDao;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;
import com.agentforge.backend.modules.group.domain.vo.GroupVo;
import com.agentforge.backend.modules.group.service.impl.GroupServiceImpl;
import com.agentforge.backend.modules.model.dao.ModelDao;
import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;
import com.agentforge.backend.modules.model.domain.vo.ModelVo;
import com.agentforge.backend.modules.model.service.impl.ModelServiceImpl;
import com.agentforge.backend.modules.usage.dao.UsageLogDao;
import com.agentforge.backend.modules.usage.domain.dto.UsageDetailDto;
import com.agentforge.backend.modules.usage.domain.pojo.UsageLogPojo;
import com.agentforge.backend.modules.usage.domain.req.UsageQueryReq;
import com.agentforge.backend.modules.usage.domain.vo.UsageVo;
import com.agentforge.backend.modules.usage.service.impl.UsageServiceImpl;
import com.agentforge.backend.modules.user.dao.UserDao;
import com.agentforge.backend.modules.user.domain.pojo.UserPojo;
import com.agentforge.backend.modules.user.domain.req.UserUpsertReq;
import com.agentforge.backend.modules.user.domain.vo.UserVo;
import com.agentforge.backend.modules.user.service.IUserService;
import com.agentforge.backend.modules.user.service.impl.UserServiceImpl;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 针对模块整改的行为回归，不依赖数据库或真实上游渠道。 */
class ModuleServicesRegressionTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void resourceInjectionAndGroupViewRejectDeletedRecords() {
        GroupDao groupDao = mock(GroupDao.class);
        GroupPojo group = new GroupPojo();
        group.setId(1L);
        group.setName("primary");
        group.setIsDeleted(0);
        when(groupDao.selectById(1L)).thenReturn(group);
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean("groupDao", GroupDao.class, () -> groupDao);
            context.register(GroupServiceImpl.class);
            context.refresh();
            GroupServiceImpl service = context.getBean(GroupServiceImpl.class);
            GroupVo view = service.get(1L);
            assertEquals("primary", view.getName());
            group.setIsDeleted(1);
            assertThrows(PlatformException.class, () -> service.get(1L));
        }
    }

    @Test
    void modelViewKeepsBillingConfigurationAndRejectsDisabledGroup() {
        ModelDao modelDao = mock(ModelDao.class);
        GroupDao groupDao = mock(GroupDao.class);
        ModelServiceImpl service = new ModelServiceImpl();
        ReflectionTestUtils.setField(service, "modelDao", modelDao);
        ReflectionTestUtils.setField(service, "groupDao", groupDao);
        ModelPojo model = new ModelPojo();
        model.setId(2L);
        model.setGroupId(1L);
        model.setCode("public-model");
        model.setStatus("ACTIVE");
        model.setCreditMultiplier(new BigDecimal("0.29"));
        when(modelDao.selectByCode("public-model")).thenReturn(model);
        GroupPojo group = new GroupPojo();
        group.setStatus("ACTIVE");
        group.setIsDeleted(0);
        when(groupDao.selectById(1L)).thenReturn(group);
        assertEquals(new BigDecimal("0.29"), service.findActive("public-model").getCreditMultiplier());
        when(modelDao.selectAvailable()).thenReturn(Collections.singletonList(model));
        assertEquals(2L, service.projections().getModels().get(0).getModelId());
        group.setStatus("DISABLED");
        assertThrows(PlatformException.class, () -> service.findActive("public-model"));
    }

    @Test
    void userIdentityViewHidesPasswordAndDoesNotReadCreditAccount() throws Exception {
        UserDao userDao = mock(UserDao.class);
        ICreditService creditService = mock(ICreditService.class);
        UserServiceImpl service = new UserServiceImpl();
        ReflectionTestUtils.setField(service, "userDao", userDao);
        ReflectionTestUtils.setField(service, "creditService", creditService);
        UserPojo user = new UserPojo();
        user.setId(3L);
        user.setUsername("alice");
        user.setStatus("ACTIVE");
        user.setPasswordHash("private-password-hash");
        when(userDao.selectById(3L)).thenReturn(user);
        JsonNode view = json.valueToTree(service.active(3L));
        assertEquals("alice", view.path("username").asText());
        assertFalse(view.has("passwordHash"));
        assertFalse(view.has("role"));
        assertFalse(view.has("tokenVersion"));
        verifyNoInteractions(creditService);
        user.setStatus("DISABLED");
        assertThrows(PlatformException.class, () -> service.active(3L));
    }

    @Test
    void administratorCannotBeRenamed() {
        UserDao userDao = mock(UserDao.class);
        UserServiceImpl service = new UserServiceImpl();
        ReflectionTestUtils.setField(service, "userDao", userDao);
        UserPojo admin = new UserPojo();
        admin.setUsername("admin");
        when(userDao.selectById(1L)).thenReturn(admin);
        UserUpsertReq request = new UserUpsertReq();
        request.setId(1L);
        request.setUsername("renamed");
        assertThrows(PlatformException.class, () -> service.save(request));
        verify(userDao, never()).updateById(any());
    }

    @Test
    void jwtAuthenticationUsesFixedAdminAndReturnsView() {
        Secrets secrets = new Secrets("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                "regression-secret-at-least-32-characters", json);
        IUserService users = mock(IUserService.class);
        AuthServiceImpl auth = new AuthServiceImpl();
        ReflectionTestUtils.setField(auth, "secrets", secrets);
        ReflectionTestUtils.setField(auth, "userService", users);
        UserVo user = new UserVo();
        user.setId(3L);
        user.setUsername("alice");
        when(users.active(3L)).thenReturn(user);
        when(users.profile(user)).thenReturn(user);
        String token = secrets.token(3L);
        assertFalse(secrets.verify(token).containsKey("ver"));
        assertSame(user, auth.authenticate("Bearer " + token, false));
        assertThrows(PlatformException.class, () -> auth.authenticate("Bearer " + token, true));
        user.setUsername("admin");
        assertSame(user, auth.authenticate("Bearer " + token, true));
    }

    @Test
    void meteringPreservesCachedTokenDiscountAndFreeAccounting() {
        GatewayBillingServiceImpl billing = new GatewayBillingServiceImpl();
        ReflectionTestUtils.setField(billing, "platformConfig", stubConfig("platform.tokens-per-credit", "5200"));
        GatewayModelDto model = new GatewayModelDto();
        model.setFree(0);
        model.setCreditMultiplier(BigDecimal.ONE);
        model.setCacheRatio(new BigDecimal("0.5"));
        Map<String, Object> usage = new HashMap<String, Object>();
        usage.put("prompt_tokens", 5200);
        usage.put("completion_tokens", 520);
        usage.put("prompt_tokens_details", Collections.singletonMap("cached_tokens", 1040));
        GatewayUsageDto log = billing.metering(model, usage, 1, 1);
        assertEquals(5720, log.getTotalTokens());
        assertEquals(5200, log.getBilledTokens());
        assertEquals(new BigDecimal("1.0000"), log.getCredits());
        assertEquals(0, log.getEstimated());
        model.setFree(1);
        log = billing.metering(model, usage, 1, 1);
        assertEquals(5720, log.getTotalTokens());
        assertEquals(0, log.getBilledTokens());
        assertEquals(0, log.getCredits().signum());
    }

    @Test
    void reservationRejectsInsufficientBalanceAndRefundRestoresReservedAmount() {
        UserCreditDao accounts = mock(UserCreditDao.class);
        GatewayBillingServiceImpl billing = new GatewayBillingServiceImpl();
        GatewayBillingStoreImpl store = new GatewayBillingStoreImpl();
        ReflectionTestUtils.setField(store, "userCreditDao", accounts);
        ReflectionTestUtils.setField(billing, "billingStore", store);
        UserCreditPojo account = new UserCreditPojo();
        account.setCreditsBalance(BigDecimal.ONE);
        account.setUnlimited(0);
        when(accounts.lockByUserId(3L)).thenReturn(account);
        assertThrows(PlatformException.class, () -> billing.reserve(3L, new BigDecimal("2"), false));
        verify(accounts, never()).changeBalance(anyLong(), any());
        GatewayReservation reservation = billing.reserve(3L, BigDecimal.ONE, false);
        billing.refund(reservation);
        verify(accounts).changeBalance(3L, BigDecimal.ONE.negate());
        verify(accounts).changeBalance(3L, BigDecimal.ONE);
        account.setUnlimited(1);
        assertEquals(0, billing.reserve(3L, new BigDecimal("99"), false).amount.signum());
    }

    @Test
    void settlementReturnsDifferenceAndSkipsDuplicateRequest() {
        UserCreditDao accounts = mock(UserCreditDao.class);
        UsageLogDao logs = mock(UsageLogDao.class);
        ICreditService credits = mock(ICreditService.class);
        GatewayBillingServiceImpl billing = new GatewayBillingServiceImpl();
        GatewayBillingStoreImpl store = new GatewayBillingStoreImpl();
        ReflectionTestUtils.setField(store, "userCreditDao", accounts);
        ReflectionTestUtils.setField(billing, "billingStore", store);
        ReflectionTestUtils.setField(store, "usageLogDao", logs);
        ReflectionTestUtils.setField(store, "creditService", credits);
        GatewayUsageDto log = new GatewayUsageDto();
        log.setRequestId("request-1");
        log.setCredits(new BigDecimal("0.6"));
        GatewayReservation reservation = new GatewayReservation(3L, BigDecimal.ONE, false);
        assertTrue(billing.settle(reservation, log));
        verify(accounts).changeBalance(3L, new BigDecimal("0.4"));
        verify(credits).record(3L, new BigDecimal("-0.6"), "CONSUME", "USAGE", "request-1", "模型调用");
        when(logs.selectByRequestId("request-1")).thenReturn(new UsageLogPojo());
        assertFalse(billing.settle(reservation, log));
        ArgumentCaptor<UsageLogPojo> persisted = ArgumentCaptor.forClass(UsageLogPojo.class);
        verify(logs, times(1)).insert(persisted.capture());
        assertEquals("request-1", persisted.getValue().getRequestId());
        assertEquals(new BigDecimal("0.6"), persisted.getValue().getCreditsCharged());
        verify(accounts, times(1)).changeBalance(anyLong(), any());
    }

    @Test
    void usageRejectsInvalidTimeRangeAndEscapesCsvCells() throws Exception {
        UsageLogDao logs = mock(UsageLogDao.class);
        UsageServiceImpl service = new UsageServiceImpl();
        ReflectionTestUtils.setField(service, "usageLogDao", logs);
        UsageQueryReq request = new UsageQueryReq();
        request.setStart("2026-12-11 13:00:00");
        request.setEnd("2026-12-11 12:00:00");
        assertThrows(PlatformException.class, () -> service.query(request));
        request.setStart("bad");
        assertThrows(PlatformException.class, () -> service.query(request));
        UsageDetailDto row = new UsageDetailDto();
        row.setUsername("=SUM(1,2)");
        row.setChannelName("a\"b");
        when(logs.selectPageList(any())).thenReturn(Collections.singletonList(row));
        StringWriter writer = new StringWriter();
        service.exportCsv(new UsageQueryReq(), writer);
        String csv = writer.toString();
        assertTrue(csv.startsWith("\ufeffrequestId,"));
        assertTrue(csv.contains("\"'=SUM(1,2)\""));
        assertTrue(csv.contains("\"a\"\"b\""));
    }

    /** 用量列表需透出失败请求的 logInfo 与状态，供前端「查看日志」展示。 */
    @Test
    void usagePageExposesFailureLogInfoAndStatus() {
        UsageLogDao logs = mock(UsageLogDao.class);
        UsageServiceImpl service = new UsageServiceImpl();
        ReflectionTestUtils.setField(service, "usageLogDao", logs);
        UsageDetailDto row = new UsageDetailDto();
        row.setRequestId("request-failed");
        row.setStatus("FAILED");
        row.setErrorMsg("CONTEXT_TOO_LONG");
        row.setLogInfo("reason=CONTEXT_TOO_LONG; attempts=1; upstreamStatus=400");
        when(logs.getPageCount(any())).thenReturn(1);
        when(logs.selectPageList(any())).thenReturn(Collections.singletonList(row));
        UsageVo vo = service.page(new UsageQueryReq()).getData().get(0);
        assertEquals("FAILED", vo.getStatus());
        assertEquals("CONTEXT_TOO_LONG", vo.getErrorMsg());
        assertEquals("reason=CONTEXT_TOO_LONG; attempts=1; upstreamStatus=400", vo.getLogInfo());
    }

    @Test
    void gatewayStreamRewritesPublicModelAndRequiresCompletionMarker() throws Exception {
        GatewayService gateway = new GatewayService();
        ReflectionTestUtils.setField(gateway, "json", json);
        String chunk = "data: {\"model\":\"upstream-model\",\"choices\":[{\"delta\":{\"content\":\"hello\"}}]}\n\n";
        MockHttpServletResponse response = new MockHttpServletResponse();
        UpstreamProtocol openai = UpstreamProtocols.of("OPENAI");
        ReflectionTestUtils.invokeMethod(gateway, "stream", stream(chunk + "data: [DONE]\n\n"),
                response, openai, "public-model", "request-1");
        assertTrue(response.getContentAsString().contains("public-model"));
        assertFalse(response.getContentAsString().contains("upstream-model"));
        assertThrows(Exception.class, () -> ReflectionTestUtils.invokeMethod(gateway, "stream", stream(chunk),
                new MockHttpServletResponse(), openai, "public-model", "request-1"));
    }

    @Test
    void gatewayReturnsUpstreamStatusAndRequestIdAndRefundsWithoutLeakingTheResponse() throws Exception {
        byte[] errorBody = "{\"error\":{\"message\":\"reflected secret\",\"type\":\"permission_error\"}}"
                .getBytes(StandardCharsets.UTF_8);
        HttpServer upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/v1/chat/completions", exchange -> {
            exchange.sendResponseHeaders(403, errorBody.length);
            try (java.io.OutputStream out = exchange.getResponseBody()) {
                out.write(errorBody);
            }
        });
        upstream.start();
        try {
            GatewayService gateway = new GatewayService();
            IGatewayModelService models = mock(IGatewayModelService.class);
            IGatewayBillingService billing = mock(IGatewayBillingService.class);
            ReflectionTestUtils.setField(gateway, "json", json);
            ReflectionTestUtils.setField(gateway, "modelService", models);
            ReflectionTestUtils.setField(gateway, "billingService", billing);
            ReflectionTestUtils.setField(gateway, "channelSelector",
                    new ChannelSelector(new InMemorySessionAffinityStore(), new ChannelHealthRegistry()));
            GatewayModelDto model = new GatewayModelDto();
            model.setGroupId(3L);
            GatewayGroupDto group = new GatewayGroupDto();
            group.setId(3L);
            group.setStrategy(GroupRouteStrategy.PRIORITY.getCode());
            GatewayChannelDto channel = new GatewayChannelDto();
            channel.setId(7L);
            channel.setBaseUrl("http://127.0.0.1:" + upstream.getAddress().getPort());
            channel.setProtocol("OPENAI");
            channel.setUpstreamModelName("private-model");
            channel.setTimeoutMs(3000);
            when(models.findActive("public-model")).thenReturn(model);
            when(models.group(3L)).thenReturn(group);
            when(models.routes(model)).thenReturn(Collections.singletonList(channel));
            when(models.decryptChannelKey(any())).thenReturn("test-credential");
            when(billing.credits(anyLong(), eq(model))).thenReturn(BigDecimal.ONE);
            GatewayReservation reservation = new GatewayReservation(1L, BigDecimal.ONE, false);
            when(billing.reserve(1L, BigDecimal.ONE, false)).thenReturn(reservation);

            ObjectNode request = json.createObjectNode().put("model", "public-model").put("stream", true);
            request.putArray("messages").addObject().put("role", "user").put("content", "test");
            MockHttpServletResponse response = new MockHttpServletResponse();
            PlatformException failure = assertThrows(PlatformException.class, () -> gateway.chat(1L, request, new MockHttpServletRequest("POST", "/v1/chat/completions"), response));
            JsonNode error = json.valueToTree(new PlatformErrors().business(failure,
                    new MockHttpServletRequest("POST", "/v1/chat/completions")).getBody());
            assertEquals(502, failure.status);
            assertEquals(403, error.path("error").path("upstream_status").asInt());
            assertEquals("PERMISSION_DENIED", error.path("error").path("reason").asText());
            assertEquals(response.getHeader("X-Request-Id"), error.path("error").path("request_id").asText());
            assertFalse(error.toString().contains("reflected secret"));
            verify(billing).refund(reservation);
            verify(billing, never()).settle(any(), any());
        } finally {
            upstream.stop(0);
        }
    }


    /**
     * 失败请求也要落用量明细：status=FAILED、保留上游响应快照、不扣积分且仍退款。
     *
     * <p>修复前失败请求只留在日志里，用量监控看不到失败记录，无法按 requestId 追溯上游返回内容。
     */
    @Test
    void gatewayFailureRecordsFailedUsageWithUpstreamSnapshot() throws Exception {
        byte[] errorBody =
                "{\"error\":{\"message\":\"context length exceeded\",\"type\":\"invalid_request_error\",\"code\":\"context_length_exceeded\"}}"
                        .getBytes(StandardCharsets.UTF_8);
        HttpServer upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext(
                "/v1/chat/completions",
                exchange -> {
                    exchange.sendResponseHeaders(400, errorBody.length);
                    try (java.io.OutputStream out = exchange.getResponseBody()) {
                        out.write(errorBody);
                    }
                });
        upstream.start();
        try {
            GatewayService gateway = new GatewayService();
            IGatewayModelService models = mock(IGatewayModelService.class);
            IGatewayBillingService billing = mock(IGatewayBillingService.class);
            ReflectionTestUtils.setField(gateway, "json", json);
            ReflectionTestUtils.setField(gateway, "modelService", models);
            ReflectionTestUtils.setField(gateway, "billingService", billing);
            ReflectionTestUtils.setField(
                    gateway,
                    "channelSelector",
                    new ChannelSelector(
                            new InMemorySessionAffinityStore(), new ChannelHealthRegistry()));

            GatewayModelDto model = new GatewayModelDto();
            model.setId(10L);
            model.setGroupId(3L);
            model.setFree(0);
            model.setCreditMultiplier(BigDecimal.ONE);
            GatewayGroupDto group = new GatewayGroupDto();
            group.setId(3L);
            group.setStrategy(GroupRouteStrategy.PRIORITY.getCode());
            GatewayChannelDto channel = new GatewayChannelDto();
            channel.setId(7L);
            channel.setBaseUrl("http://127.0.0.1:" + upstream.getAddress().getPort());
            channel.setProtocol("OPENAI");
            channel.setUpstreamModelName("private-model");
            channel.setTimeoutMs(3000);
            when(models.findActive("public-model")).thenReturn(model);
            when(models.group(3L)).thenReturn(group);
            when(models.routes(model)).thenReturn(Collections.singletonList(channel));
            when(models.decryptChannelKey(any())).thenReturn("test-credential");
            when(billing.credits(anyLong(), eq(model))).thenReturn(BigDecimal.ONE);
            GatewayReservation reservation = new GatewayReservation(1L, BigDecimal.ONE, false);
            when(billing.reserve(eq(1L), any(BigDecimal.class), eq(false))).thenReturn(reservation);

            ObjectNode request =
                    json.createObjectNode().put("model", "public-model").put("stream", false);
            request.putArray("messages").addObject().put("role", "user").put("content", "test");
            MockHttpServletResponse response = new MockHttpServletResponse();
            assertThrows(
                    PlatformException.class,
                    () ->
                            gateway.chat(
                                    1L,
                                    request,
                                    new MockHttpServletRequest("POST", "/v1/chat/completions"),
                                    response));

            ArgumentCaptor<GatewayUsageDto> failed = ArgumentCaptor.forClass(GatewayUsageDto.class);
            verify(billing).recordFailure(failed.capture());
            GatewayUsageDto usage = failed.getValue();
            assertEquals("FAILED", usage.getStatus());
            assertEquals("CONTEXT_TOO_LONG", usage.getErrorMsg());
            assertEquals(Integer.valueOf(400), usage.getHttpStatus());
            assertEquals(0, usage.getCredits().signum());
            assertEquals(0, usage.getCreditsCharged().signum());
            assertEquals(0, usage.getOutputTokens().intValue());
            assertTrue(usage.getInputTokens() > 0, "失败也应记录估算输入 token");
            String logInfo = usage.getLogInfo();
            assertNotNull(logInfo);
            assertTrue(logInfo.contains("reason=CONTEXT_TOO_LONG"));
            assertTrue(logInfo.contains("attempts=1"));
            assertTrue(logInfo.contains("upstreamStatus=400"));
            assertTrue(logInfo.contains("context length exceeded"));
            verify(billing).refund(reservation);
            verify(billing, never()).settle(any(), any());
        } finally {
            upstream.stop(0);
        }
    }

    /** 流内 error 帧同样带快照：请求级错误不应被误判成渠道故障。 */
    @Test
    void gatewayStreamErrorFrameCarriesUpstreamSnapshot() {
        GatewayService gateway = new GatewayService();
        ReflectionTestUtils.setField(gateway, "json", json);
        String frame =
                "data: {\"error\":{\"message\":\"context window full\",\"code\":\"context_length_exceeded\"}}\n\n";
        MockHttpServletResponse response = new MockHttpServletResponse();
        GatewayUpstreamException failure =
                assertThrows(
                        GatewayUpstreamException.class,
                        () ->
                                ReflectionTestUtils.invokeMethod(
                                        gateway,
                                        "stream",
                                        stream(frame),
                                        response,
                                        UpstreamProtocols.of("OPENAI"),
                                        "public-model",
                                        "request-err"));
        assertEquals("CONTEXT_TOO_LONG", failure.reasonName());
        assertNotNull(failure.upstreamSnapshot());
        assertTrue(failure.upstreamSnapshot().contains("context window full"));
        assertFalse(failure.shouldCircuitChannel());
    }

    /** 失败用量落库幂等且绝不扣费：重复 requestId 跳过，不写积分流水。 */
    @Test
    void recordFailureIsIdempotentAndNeverCharges() {
        UserCreditDao accounts = mock(UserCreditDao.class);
        UsageLogDao logs = mock(UsageLogDao.class);
        ICreditService credits = mock(ICreditService.class);
        GatewayBillingServiceImpl billing = new GatewayBillingServiceImpl();
        GatewayBillingStoreImpl store = new GatewayBillingStoreImpl();
        ReflectionTestUtils.setField(store, "userCreditDao", accounts);
        ReflectionTestUtils.setField(store, "usageLogDao", logs);
        ReflectionTestUtils.setField(store, "creditService", credits);
        ReflectionTestUtils.setField(billing, "billingStore", store);

        GatewayUsageDto usage = new GatewayUsageDto();
        usage.setRequestId("request-failed");
        usage.setStatus("FAILED");
        usage.setLogInfo("reason=CONTEXT_TOO_LONG; attempts=1");
        billing.recordFailure(usage);
        ArgumentCaptor<UsageLogPojo> persisted = ArgumentCaptor.forClass(UsageLogPojo.class);
        verify(logs, times(1)).insert(persisted.capture());
        assertEquals("FAILED", persisted.getValue().getStatus());
        assertEquals("reason=CONTEXT_TOO_LONG; attempts=1", persisted.getValue().getLogInfo());

        when(logs.selectByRequestId("request-failed")).thenReturn(new UsageLogPojo());
        billing.recordFailure(usage);
        verify(logs, times(1)).insert(any(UsageLogPojo.class));
        verifyNoInteractions(credits);
        verify(accounts, never()).changeBalance(anyLong(), any());
        billing.recordFailure(null);
        billing.recordFailure(new GatewayUsageDto());
    }

    /** 冷却时长 0 表示不熔断，后台保存应允许；积分兑换率仍必须为正数。 */
    @Test
    void systemConfigAllowsZeroOnlyForCooldownKey() {
        com.agentforge.backend.modules.config.dao.SystemConfigDao configDao =
                mock(com.agentforge.backend.modules.config.dao.SystemConfigDao.class);
        com.agentforge.backend.modules.config.service.impl.SystemConfigServiceImpl service =
                new com.agentforge.backend.modules.config.service.impl.SystemConfigServiceImpl();
        ReflectionTestUtils.setField(service, "systemConfigDao", configDao);
        ReflectionTestUtils.setField(
                service,
                "platformConfigProvider",
                mock(
                        com.agentforge.backend.modules.config.support.PlatformConfigProvider
                                .class));

        com.agentforge.backend.modules.config.domain.pojo.SystemConfigPojo cooldown =
                new com.agentforge.backend.modules.config.domain.pojo.SystemConfigPojo();
        cooldown.setConfigKey("gateway.channel-cooldown-ms");
        cooldown.setValueType("NUMBER");
        when(configDao.selectByKey("gateway.channel-cooldown-ms")).thenReturn(cooldown);

        com.agentforge.backend.modules.config.domain.req.SystemConfigUpdateReq req =
                new com.agentforge.backend.modules.config.domain.req.SystemConfigUpdateReq();
        req.setConfigKey("gateway.channel-cooldown-ms");
        req.setConfigValue("0");
        service.update(req);
        assertEquals("0", cooldown.getConfigValue());
        verify(configDao).updateById(cooldown);

        req.setConfigValue("-1");
        assertThrows(PlatformException.class, () -> service.update(req));

        com.agentforge.backend.modules.config.domain.pojo.SystemConfigPojo rate =
                new com.agentforge.backend.modules.config.domain.pojo.SystemConfigPojo();
        rate.setConfigKey("platform.tokens-per-credit");
        rate.setValueType("NUMBER");
        when(configDao.selectByKey("platform.tokens-per-credit")).thenReturn(rate);
        com.agentforge.backend.modules.config.domain.req.SystemConfigUpdateReq zeroRate =
                new com.agentforge.backend.modules.config.domain.req.SystemConfigUpdateReq();
        zeroRate.setConfigKey("platform.tokens-per-credit");
        zeroRate.setConfigValue("0");
        assertThrows(PlatformException.class, () -> service.update(zeroRate));
    }

    /**
     * Xinference 渠道端到端：请求侧注入关闭思考参数，流式分片的 reasoning_content 归位到 content。
     *
     * <p>这是本次改造的核心回归点——若不注入思考开关、不归位字段，桌面端只会显示「深度思考」而正文空白。
     */
    @Test
    void gatewayForwardsXinferenceThinkingSwitchAndRelocatesReasoning() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> capturedBody =
                new java.util.concurrent.atomic.AtomicReference<String>();
        byte[] sseBody =
                ("data: {\"choices\":[{\"delta\":{\"content\":null,"
                                + "\"reasoning_content\":\"你好呀\"}}]}\n\n"
                                + "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":3,"
                                + "\"completion_tokens\":4,\"total_tokens\":7}}\n\n"
                                + "data: [DONE]\n\n")
                        .getBytes(StandardCharsets.UTF_8);
        HttpServer upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/v1/chat/completions", exchange -> {
            capturedBody.set(
                    new String(
                            readAll(exchange.getRequestBody()), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, sseBody.length);
            try (java.io.OutputStream out = exchange.getResponseBody()) {
                out.write(sseBody);
            }
        });
        upstream.start();
        try {
            GatewayService gateway = new GatewayService();
            IGatewayModelService models = mock(IGatewayModelService.class);
            IGatewayBillingService billing = mock(IGatewayBillingService.class);
            ReflectionTestUtils.setField(gateway, "json", json);
            ReflectionTestUtils.setField(gateway, "modelService", models);
            ReflectionTestUtils.setField(gateway, "billingService", billing);
            ReflectionTestUtils.setField(gateway, "channelSelector",
                    new ChannelSelector(new InMemorySessionAffinityStore(), new ChannelHealthRegistry()));
            GatewayModelDto model = new GatewayModelDto();
            model.setGroupId(3L);
            GatewayGroupDto group = new GatewayGroupDto();
            group.setId(3L);
            group.setStrategy(GroupRouteStrategy.PRIORITY.getCode());
            GatewayChannelDto channel = new GatewayChannelDto();
            channel.setId(9L);
            channel.setBaseUrl("http://127.0.0.1:" + upstream.getAddress().getPort());
            channel.setProtocol("XINFERENCE");
            channel.setUpstreamModelName("qwen3-local");
            channel.setTimeoutMs(3000);
            when(models.findActive("public-model")).thenReturn(model);
            when(models.group(3L)).thenReturn(group);
            when(models.routes(model)).thenReturn(Collections.singletonList(channel));
            when(models.decryptChannelKey(any())).thenReturn("test-credential");
            when(billing.credits(anyLong(), eq(model))).thenReturn(BigDecimal.ONE);
            GatewayReservation reservation = new GatewayReservation(1L, BigDecimal.ONE, false);
            when(billing.reserve(1L, BigDecimal.ONE, false)).thenReturn(reservation);
            GatewayUsageDto usageLog = new GatewayUsageDto();
            when(billing.metering(any(), any(), anyInt(), anyInt())).thenReturn(usageLog);

            ObjectNode request = json.createObjectNode().put("model", "public-model").put("stream", true);
            request.putArray("messages").addObject().put("role", "user").put("content", "你好");
            MockHttpServletResponse response = new MockHttpServletResponse();
            gateway.chat(1L, request, new MockHttpServletRequest("POST", "/v1/chat/completions"), response);

            JsonNode forwarded = json.readTree(capturedBody.get());
            assertEquals("off", forwarded.path("reasoning_effort").asText());
            assertFalse(
                    forwarded.path("chat_template_kwargs").path("enable_thinking").asBoolean(true));
            assertTrue(forwarded.path("stream_options").path("include_usage").asBoolean());

            String sse = response.getContentAsString();
            assertTrue(sse.contains("你好呀"), "正文应从 reasoning_content 归位到 content");
            assertFalse(sse.contains("reasoning_content\":\"你好呀"));
            assertTrue(sse.contains("public-model"));
            assertFalse(sse.contains("qwen3-local"));
            assertTrue(sse.endsWith("data: [DONE]\n\n"));
            verify(billing).settle(eq(reservation), any());
        } finally {
            upstream.stop(0);
        }
    }

    /** 读取请求体字节流，供 mock 上游断言转发内容。 */
    private static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, n);
        }
        return buffer.toByteArray();
    }

    @Test
    void gatewayAdapterCopiesOnlyGatewayConfigurationAndRouteFields() {
        IModelService models = mock(IModelService.class);
        IGroupService groups = mock(IGroupService.class);
        GatewayModelStoreImpl store = new GatewayModelStoreImpl();
        ReflectionTestUtils.setField(store, "modelService", models);
        ReflectionTestUtils.setField(store, "groupService", groups);
        GatewayModelServiceImpl adapter = new GatewayModelServiceImpl();
        ReflectionTestUtils.setField(adapter, "modelStore", store);
        ModelVo model = new ModelVo();
        model.setId(2L);
        model.setGroupId(1L);
        model.setCode("public-model");
        model.setCreditMultiplier(new BigDecimal("0.29"));
        when(models.findActive("public-model")).thenReturn(model);
        GatewayModelDto snapshot = adapter.findActive("public-model");
        assertEquals(new BigDecimal("0.29"), snapshot.getCreditMultiplier());
        GroupVo group = new GroupVo();
        group.setId(1L);
        group.setStrategy(GroupRouteStrategy.ROUND_ROBIN.getCode());
        when(groups.get(1L)).thenReturn(group);
        assertEquals(GroupRouteStrategy.ROUND_ROBIN.getCode(), adapter.group(1L).getStrategy());
        ChannelRouteDto route = new ChannelRouteDto();
        route.setId(7L);
        route.setTimeoutMs(5000);
        route.setProtocol("OPENAI");
        route.setApiKeyCipher("cipher");
        route.setUpstreamModelName("private-model");
        when(models.routes(any(ModelVo.class))).thenReturn(Collections.singletonList(route));
        GatewayChannelDto candidate = adapter.routes(snapshot).get(0);
        assertEquals(7L, candidate.getId());
        assertEquals("cipher", candidate.getApiKeyCipher());
        assertEquals(5000, candidate.getTimeoutMs());
        assertEquals("private-model", candidate.getUpstreamModelName());
    }

    @Test
    void gatewayModelEndpointUsesOnlyCoreServiceContract() {
        IGatewayModelService models = mock(IGatewayModelService.class);
        when(models.availableModelCodes()).thenReturn(Collections.singletonList("public-model"));
        GatewayController controller = new GatewayController();
        ReflectionTestUtils.setField(controller, "modelService", models);
        assertEquals("public-model", controller.models().getData().get(0).getId());

        IModelService backendModels = mock(IModelService.class);
        GatewayModelStoreImpl store = new GatewayModelStoreImpl();
        ReflectionTestUtils.setField(store, "modelService", backendModels);
        GatewayModelServiceImpl adapter = new GatewayModelServiceImpl();
        ReflectionTestUtils.setField(adapter, "modelStore", store);
        ModelProjectionVo model = new ModelProjectionVo();
        model.setCode("public-model");
        ModelProjectionListVo projection = new ModelProjectionListVo();
        projection.setModels(Collections.singletonList(model));
        when(backendModels.projections()).thenReturn(projection);
        assertEquals(Collections.singletonList("public-model"), adapter.availableModelCodes());
    }

    private ByteArrayInputStream stream(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    /** 简易内存配置桩：给定值按 NUMBER 解析，其余键返回默认值。 */
    private IPlatformConfig stubConfig(String key, String value) {
        return new IPlatformConfig() {
            @Override
            public String get(String k, String def) {
                return key.equals(k) ? value : def;
            }

            @Override
            public BigDecimal getDecimal(String k, BigDecimal def) {
                return key.equals(k) ? new BigDecimal(value) : def;
            }

            @Override
            public int getInt(String k, int def) {
                return key.equals(k) ? Integer.parseInt(value) : def;
            }

            @Override
            public boolean getBool(String k, boolean def) {
                return key.equals(k) ? Boolean.parseBoolean(value) : def;
            }
        };
    }
}
