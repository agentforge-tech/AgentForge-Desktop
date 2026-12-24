package cloud.changlu.agentforge.desktop.modules.chat.interrupt;

import cloud.changlu.agentforge.agent.ReActAgent;
import cloud.changlu.agentforge.agent.component.governance.PermissionInterruptModule;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.AgentSuspendInfo;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.ApprovalAction;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.InterruptBatchResumeCommand;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.InterruptResponse;
import cloud.changlu.agentforge.agent.domain.pojo.AgentSettings;
import cloud.changlu.agentforge.agent.extend.memory.window.MessageWindowChatMemoryProvider;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.SessionLifecycleMiddleware;
import cloud.changlu.agentforge.model.chat.StreamingChatModel;
import cloud.changlu.agentforge.model.chat.message.AiMessage;
import cloud.changlu.agentforge.model.chat.response.ChatResponse;
import cloud.changlu.agentforge.model.chat.response.FinishReason;
import cloud.changlu.agentforge.model.tool.Tool;
import cloud.changlu.agentforge.model.tool.execution.ToolService;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.domain.req.AgentRequest;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.AgentInterruptSnapshot;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.InterruptBatchStatus;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.InterruptRequest;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.InterruptType;
import cloud.changlu.agentforge.agent.component.governance.interrupt.spi.AgentInterruptStore;
import cloud.changlu.agentforge.agent.component.governance.permission.domain.PermissionMode;
import cloud.changlu.agentforge.desktop.modules.chat.context.DesktopAgentContextAccessor;
import cloud.changlu.agentforge.desktop.modules.chat.context.DesktopExecutionContext;
import cloud.changlu.agentforge.model.chat.message.ToolExecutionRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "agentforge.desktop.root-dir=target/test-interrupt-store")
class SqliteAgentInterruptStoreTest {

    @Autowired private AgentInterruptStore store;
    @Autowired private DesktopAgentContextAccessor contextAccessor;

    @Autowired private SessionLifecycleMiddleware lifecycle;
    @Autowired private cloud.changlu.agentforge.desktop.modules.chat.middleware.ServiceStreamingMiddleware streaming;

    public static class CountingTool {
        final AtomicInteger calls = new AtomicInteger();

        @Tool(name = "countCall", value = "Count approved calls")
        public String countCall() {
            return Integer.toString(calls.incrementAndGet());
        }
    }

    @Test
    void fiveSequentialApprovalsKeepDesktopOwnerAcrossNewExecutions() {
        String session = "offline-" + UUID.randomUUID();
        long messageId = -1630L;
        lifecycle.registerRun(session, session, -1L, messageId);
        CountingTool counter = new CountingTool();
        ToolService tools = new ToolService();
        tools.tools(counter);
        AtomicInteger rounds = new AtomicInteger();
        StreamingChatModel model = new StreamingChatModel() {
            @Override
            public void chat(cloud.changlu.agentforge.model.chat.request.ChatRequest request,
                    cloud.changlu.agentforge.model.chat.response.StreamingChatResponseHandler handler) {
                int round = rounds.incrementAndGet();
                if (round > 5) {
                    handler.onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("done"))
                            .finishReason(FinishReason.STOP).build());
                    return;
                }
                ToolExecutionRequest call = ToolExecutionRequest.from("tool-" + round, "countCall", "{}");
                handler.onCompleteResponse(ChatResponse.builder()
                        .aiMessage(AiMessage.from(Collections.singletonList(call)))
                        .finishReason(FinishReason.TOOL_EXECUTION).build());
            }
        };
        ReActAgent agent = ReActAgent.builder().agentName("offline").description("offline")
                .systemPrompt("offline").streamingChatModel(model).toolService(tools)
                .chatMemoryProvider(new MessageWindowChatMemoryProvider(100))
                .agentSettings(AgentSettings.builder().aiCallRetry(0).build())
                .middleware(lifecycle)
                .permissionInterruptModule(PermissionInterruptModule.safeDefaults()
                        .ask("countCall", ".*").interruptStore(store).build()).build();
        Map<String, Object> attributes = chatContext(session, messageId).getExtensions();
        attributes.put(DesktopAgentContextAccessor.SESSION_PK, -1L);
        AtomicReference<AgentSuspendInfo> waiting = new AtomicReference<>();
        AtomicReference<ChatResponse> completed = new AtomicReference<>();
        agent.runStream(AgentRequest.builder().memoryId(session).executionId("initial")
                .extensions(attributes).question("five approvals").build())
                .onSuspended(waiting::set).start();
        for (int round = 1; round <= 5; round++) {
            AgentSuspendInfo pending = waiting.getAndSet(null);
            assertNotNull(pending, "missing approval " + round);
            AgentInterruptSnapshot snapshot = store.get(pending.getBatchId());
            assertEquals(InterruptBatchStatus.PENDING, snapshot.getStatus());
            assertEquals(Long.valueOf(messageId), contextAccessor.requireForHitl(snapshot).getAiMessageId());
            assertEquals(round - 1, counter.calls.get());
            InterruptResponse response = new InterruptResponse(
                    pending.getInterrupts().get(0).getInterruptId(), ApprovalAction.APPROVE_ONCE, null);
            agent.resumeInterruptStream(new InterruptBatchResumeCommand(pending.getBatchId(),
                    Collections.singletonList(response)))
                    .onSuspended(waiting::set).onCompleteResponse(completed::set).start();
            assertEquals(InterruptBatchStatus.COMPLETED, store.get(pending.getBatchId()).getStatus());
        }
        assertEquals(5, counter.calls.get());
        assertEquals("done", completed.get().aiMessage().text());
    }

    @Test
    void snapshotLifecycleUsesDatabaseCas() {
        String batchId = "batch_" + UUID.randomUUID();
        String sessionId = "session-" + UUID.randomUUID();
        ToolExecutionRequest bash =
                ToolExecutionRequest.from(
                        "call_" + UUID.randomUUID(),
                        "bash",
                        "{\"command\":\"rm -rf build\"}");
        AgentInterruptSnapshot snapshot =
                AgentInterruptSnapshot.initial(
                        batchId,
                        sessionId,
                        "exec-" + UUID.randomUUID(),
                        2,
                        Collections.singletonList(bash),
                        Collections.singletonList(
                                new InterruptRequest(
                                        "int_" + UUID.randomUUID(),
                                        InterruptType.PERMISSION_APPROVAL,
                                        bash,
                                        null)));

        store.save(snapshot, chatContext(sessionId, 9012L));
        AgentInterruptSnapshot loaded = store.get(batchId);
        assertEquals(InterruptBatchStatus.PENDING, loaded.getStatus());
        assertEquals(bash.arguments(), loaded.getToolRequests().get(0).arguments());
        assertEquals(
                "9012", loaded.getContextAttributes().get(DesktopAgentContextAccessor.AI_MESSAGE_ID));
        assertEquals(
                "agt_test", loaded.getContextAttributes().get(DesktopAgentContextAccessor.AID));
        assertThrows(IllegalStateException.class, () -> store.save(snapshot, chatContext(sessionId, 9012L)));

        store.claim(batchId);
        assertEquals(InterruptBatchStatus.RESUMING, store.get(batchId).getStatus());
        IllegalStateException resumed =
                assertThrows(IllegalStateException.class, () -> store.claim(batchId));
        assertTrue(resumed.getMessage().contains("being resumed"));

        store.complete(batchId);
        assertEquals(InterruptBatchStatus.COMPLETED, store.get(batchId).getStatus());
        IllegalStateException completed =
                assertThrows(IllegalStateException.class, () -> store.claim(batchId));
        assertTrue(completed.getMessage().contains("already completed"));

        store.complete("missing_" + UUID.randomUUID());
    }

    @Test
    void cancelPendingByMemoryIdOnlyCancelsPending() {
        String sessionId = "session-" + UUID.randomUUID();
        ToolExecutionRequest bash =
                ToolExecutionRequest.from("call_" + UUID.randomUUID(), "bash", "{\"command\":\"ls\"}");
        AgentInterruptSnapshot pending =
                AgentInterruptSnapshot.initial(
                        "batch_" + UUID.randomUUID(),
                        sessionId,
                        "exec-" + UUID.randomUUID(),
                        1,
                        Collections.singletonList(bash),
                        Collections.singletonList(
                                new InterruptRequest(
                                        "int_" + UUID.randomUUID(),
                                        InterruptType.PERMISSION_APPROVAL,
                                        bash,
                                        null)));
        store.save(pending, chatContext(sessionId, 1L));

        AgentInterruptSnapshot cancelled = store.cancelPendingByMemoryId(sessionId);
        assertNotNull(cancelled);
        assertEquals(InterruptBatchStatus.CANCELLED, store.get(pending.getBatchId()).getStatus());
        assertNull(store.cancelPendingByMemoryId(sessionId));
    }

    @Test
    void saveWithoutAttributionFailsClosed() {
        String sessionId = "session-" + UUID.randomUUID();
        ToolExecutionRequest bash =
                ToolExecutionRequest.from("call_" + UUID.randomUUID(), "bash", "{\"command\":\"ls\"}");
        AgentInterruptSnapshot snapshot =
                AgentInterruptSnapshot.initial(
                        "batch_" + UUID.randomUUID(),
                        sessionId,
                        "exec-" + UUID.randomUUID(),
                        1,
                        Collections.singletonList(bash),
                        Collections.singletonList(
                                new InterruptRequest(
                                        "int_" + UUID.randomUUID(),
                                        InterruptType.PERMISSION_APPROVAL,
                                        bash,
                                        null)));

        IllegalStateException error =
                assertThrows(
                        IllegalStateException.class,
                        () -> store.save(snapshot, AgentChatContext.builder().build()));
        assertTrue(error.getMessage().contains("HITL_CONTEXT_ATTRIBUTE_MISSING"));
    }

    @Test
    void missingOwnerReportsStreamErrorAndClosesOnlyTheMatchingExecution() {
        String session = "failure-" + UUID.randomUUID();
        lifecycle.registerRun(session, session, -1L, -99L);
        AgentRequest request = AgentRequest.builder().memoryId(session).question("offline").build();
        AgentChatContext current = AgentChatContext.builder().request(request).executionId("current").build();
        AgentChatContext stale = AgentChatContext.builder().request(request).executionId("stale").build();
        lifecycle.onInitComplete(current);
        java.util.List<String> events = new java.util.ArrayList<>();
        streaming.bind(session, event -> events.add(event.getEvent()));
        ToolExecutionRequest tool = ToolExecutionRequest.from("tool", "countCall", "{}");
        for (AgentChatContext context : new AgentChatContext[] {stale, current}) {
            AgentInterruptSnapshot snapshot = AgentInterruptSnapshot.initial(
                    "batch_" + UUID.randomUUID(), session, context.getExecutionId(), 1,
                    Collections.singletonList(tool), Collections.singletonList(
                            new InterruptRequest("id", InterruptType.PERMISSION_APPROVAL, tool, null)));
            IllegalStateException failure = assertThrows(IllegalStateException.class,
                    () -> store.save(snapshot, context));
            assertTrue(failure.getMessage().contains("HITL_CONTEXT_ATTRIBUTE_MISSING"));
            if (context == stale) {
                assertTrue(events.isEmpty());
                assertTrue(lifecycle.ownsExecution(current));
            }
        }
        assertEquals(Collections.singletonList("error"), events);
        assertEquals(false, lifecycle.ownsExecution(current));
    }

    private AgentChatContext chatContext(String sessionId, Long aiMessageId) {
        Map<String, Object> extensions = new HashMap<String, Object>();
        contextAccessor.write(
                extensions,
                new DesktopExecutionContext(
                        aiMessageId,
                        sessionId,
                        1L,
                        "agt_test",
                        2L,
                        "/tmp/workspace",
                        PermissionMode.DEFAULT));
        return AgentChatContext.builder()
                .request(
                        AgentRequest.builder()
                                .memoryId(sessionId)
                                .question("test")
                                .build())
                .extensions(extensions)
                .build();
    }
}
