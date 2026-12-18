package cloud.changlu.agentforge.desktop.modules.agent.middlewares.context;

import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.domain.req.AgentRequest;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.ServiceStreamingMiddleware;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.SessionLifecycleMiddleware;
import cloud.changlu.agentforge.desktop.modules.trace.middleware.DesktopTraceMiddleware;
import cloud.changlu.agentforge.model.chat.message.AiMessage;
import cloud.changlu.agentforge.model.chat.message.UserMessage;
import cloud.changlu.agentforge.model.chat.request.ChatRequest;
import cloud.changlu.agentforge.model.chat.response.ChatResponse;
import cloud.changlu.agentforge.model.chat.response.TokenUsage;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class ContextUsageMiddlewareTest {

    @Test
    void pushesMemoryTokensAndCumulativeSessionCacheRate() {
        ServiceStreamingMiddleware streaming = mock(ServiceStreamingMiddleware.class);
        SessionLifecycleMiddleware lifecycle = mock(SessionLifecycleMiddleware.class);
        ContextUsageMiddleware middleware =
                new ContextUsageMiddleware(streaming, lifecycle, new ContextTokenEstimator());

        AgentChatContext context = context("session-1", 2);
        ChatRequest request =
                ChatRequest.builder().message(UserMessage.from("hello context")).build();

        middleware.beforeModelCall(1, request, context);
        middleware.afterModelCall(1, request, response(100, 10, 40), context);
        middleware.beforeModelCall(2, request, context);
        middleware.afterModelCall(2, request, response(100, 10, 60), context);

        ArgumentCaptor<StreamEventResponse> captor =
                ArgumentCaptor.forClass(StreamEventResponse.class);
        verify(streaming, times(2)).publish(any(), captor.capture());
        verify(lifecycle, times(2)).collectEvent(any(), any());

        StreamEventResponse last = captor.getAllValues().get(1);
        assertEquals("context", last.getEvent());
        assertEquals("usage", last.getType());

        Map<?, ?> content = (Map<?, ?>) last.getContent();
        assertTrue(((Number) content.get("tokens")).intValue() > 0);
        assertEquals(200L, ((Number) content.get("inputTokens")).longValue());
        assertEquals(100L, ((Number) content.get("cachedTokens")).longValue());
        assertEquals(50, ((Number) content.get("cacheUsedPercent")).intValue());
        assertEquals(2, ((Number) content.get("questionRound")).intValue());
    }

    private static AgentChatContext context(String memoryId, int round) {
        Map<String, Object> extensions = new HashMap<String, Object>();
        extensions.put(DesktopTraceMiddleware.EXT_QUESTION_ROUND, round);
        AgentRequest request =
                AgentRequest.builder().memoryId(memoryId).question("question").build();
        return AgentChatContext.builder().request(request).extensions(extensions).build();
    }

    private static ChatResponse response(long input, long output, long cached) {
        return ChatResponse.builder()
                .aiMessage(AiMessage.from("ok"))
                .tokenUsage(new TokenUsage(input, output, input + output, cached))
                .build();
    }
}
