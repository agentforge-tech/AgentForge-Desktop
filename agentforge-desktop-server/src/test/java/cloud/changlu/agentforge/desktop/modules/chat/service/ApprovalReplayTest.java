package cloud.changlu.agentforge.desktop.modules.chat.service;

import cloud.changlu.agentforge.desktop.modules.chat.event.sink.store.BufferedMessageEventSink;
import cloud.changlu.agentforge.desktop.modules.chat.event.store.memory.InMemoryMessageEventStore;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.SessionLifecycleMiddleware;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMapper;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMessageMapper;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApprovalReplayTest {
    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryMessageEventStore store = new InMemoryMessageEventStore();
    private final AgentSessionMessageMapper messages = mock(AgentSessionMessageMapper.class);
    private final MessageEventSnapshotService snapshots =
            new MessageEventSnapshotService(store, messages, json);
    private final SessionLifecycleMiddleware lifecycle = new SessionLifecycleMiddleware(
            mock(AgentSessionMapper.class), messages, snapshots, json);

    private StreamEventResponse interrupt(String type) {
        StreamEventResponse event = new StreamEventResponse();
        event.setEvent("interrupt");
        event.setType(type);
        return event;
    }

    private JsonNode snapshot(int status) throws Exception {
        ArgumentCaptor<String> captured = ArgumentCaptor.forClass(String.class);
        verify(messages).updateSnapshot(eq(1618L), eq(status), captured.capture(), anyString());
        return json.readTree(captured.getValue());
    }

    @Test
    void waitingAndResumeUsePersistedSequenceAcrossSinkReplacement() throws Exception {
        lifecycle.registerRun("session", "session", 398L, 1618L);
        BufferedMessageEventSink sink = new BufferedMessageEventSink(1618L, store, json);
        StreamEventResponse text = new StreamEventResponse();
        text.setEvent("resp");
        text.setContent("before");
        sink.publish(text);
        StreamEventResponse request = interrupt("interrupt_requested");
        sink.publish(request);
        lifecycle.markWaitingForHitl("session", request);
        JsonNode waiting = snapshot(8);
        assertEquals(2, waiting.size());
        assertEquals("before", waiting.get(0).path("content").asText());
        assertEquals(2, waiting.get(1).path("eventSeq").asInt());

        BufferedMessageEventSink resumed = new BufferedMessageEventSink(1618L, store, json);
        StreamEventResponse start = interrupt("interrupt_resuming");
        resumed.publish(start);
        lifecycle.markResuming("session", start);
        JsonNode running = snapshot(2);
        assertEquals(3, running.size());
        assertEquals("interrupt_resuming", running.get(2).path("type").asText());
        assertEquals(3, running.get(2).path("eventSeq").asInt());
        resumed.publish(interrupt("interrupt_resumed"));
        assertEquals(1, store.readAfter(1618L, 3, 100).size());
        assertEquals(4, json.readTree(snapshots.saveSnapshot(1618L)).size());
    }

    @Test
    void storedSequenceOverridesMissingOrStalePayloadSequence() throws Exception {
        store.append(1, 1, "resp", "{}");
        store.append(1, 2, "interrupt", "{\"eventSeq\":99}");
        JsonNode result = json.readTree(snapshots.buildSnapshot(1));
        assertEquals(1, result.get(0).path("eventSeq").asInt());
        assertEquals(2, result.get(1).path("eventSeq").asInt());
        verifyNoInteractions(messages);
    }

    @Test
    void directStreamKeepsWaitingSnapshotWithoutStoredEvents() throws Exception {
        lifecycle.registerRun("session", "session", 398L, 1618L);
        lifecycle.markWaitingForHitl("session", interrupt("interrupt_requested"));
        assertEquals("interrupt_requested", snapshot(8).get(0).path("type").asText());
        assertNull(snapshots.saveSnapshot(1618L));
        verify(messages, never()).updateEvents(anyLong(), anyString(), anyString());
    }
}
