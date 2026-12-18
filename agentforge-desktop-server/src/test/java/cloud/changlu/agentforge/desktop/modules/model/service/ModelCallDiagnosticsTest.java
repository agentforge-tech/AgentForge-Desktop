package cloud.changlu.agentforge.desktop.modules.model.service;

import cloud.changlu.agentforge.model.exception.ModelException;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModelCallDiagnosticsTest {
    @Test
    void retainsGatewayStatusReasonAndRequestIdWithoutDisplayingRawBody() {
        String id = "d867ea5a-53b7-40d6-8cb6-bfad8447aaa5";
        ModelException error =
                new ModelException(
                        "HTTP 502",
                        502,
                        "{\"error\":{\"code\":\"UPSTREAM_ERROR\",\"reason\":\"PERMISSION_DENIED\","
                                + "\"upstream_status\":403,\"request_id\":\""
                                + id
                                + "\",\"message\":\"reflected secret\"}}");
        assertEquals(
                "上游渠道没有调用权限（网关 HTTP 502，上游 HTTP 403，请求 ID " + id + "）",
                ModelCallDiagnostics.message(new IllegalStateException(error)));
    }

    @Test
    void recoversUpstreamStatusFromLegacyGatewayAndHandlesNonJson() {
        ModelException legacy =
                new ModelException(
                        "HTTP 502",
                        502,
                        "{\"error\":{\"code\":\"UPSTREAM_ERROR\",\"message\":\"上游请求失败（403）\"}}");
        assertEquals("模型接口拒绝访问（网关 HTTP 502，上游 HTTP 403）", ModelCallDiagnostics.message(legacy));
        assertEquals(
                "模型服务暂不可用（HTTP 502）",
                ModelCallDiagnostics.message(
                        new ModelException("HTTP 502", 502, "<html>raw error</html>")));
    }
}
