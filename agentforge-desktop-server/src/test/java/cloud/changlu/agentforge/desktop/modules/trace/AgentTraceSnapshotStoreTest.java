package cloud.changlu.agentforge.desktop.modules.trace;

import cloud.changlu.agentforge.agent.extend.middlewares.trace.domain.AgentTraceSnapshot;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.domain.AgentTraceSnapshotStatus;
import cloud.changlu.agentforge.desktop.modules.trace.dao.AgentTraceSnapshotMapper;
import cloud.changlu.agentforge.desktop.modules.trace.domain.AgentTraceSnapshotPojo;
import cloud.changlu.agentforge.desktop.modules.trace.middleware.DesktopTraceMiddleware;
import cloud.changlu.agentforge.desktop.modules.trace.service.DesktopAgentTraceCollector;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "agentforge.desktop.root-dir=target/test-agent-trace")
class AgentTraceSnapshotStoreTest {

    @Autowired private DesktopAgentTraceCollector collector;
    @Autowired private AgentTraceSnapshotMapper mapper;

    @Test
    void collectorPersistsStepAndRoundFinalWithBusinessFields() {
        String memoryId = "trace-" + UUID.randomUUID();

        collector.onSnapshot(
                snapshot(memoryId, 1, "STEP", false, AgentTraceSnapshotStatus.CONTINUE, 500L, 2));
        collector.onSnapshot(
                snapshot(
                        memoryId,
                        2,
                        "ROUND_FINAL",
                        true,
                        AgentTraceSnapshotStatus.NORMAL,
                        900L,
                        2));

        List<AgentTraceSnapshotPojo> rows = mapper.selectByMemoryId(memoryId);
        assertEquals(2, rows.size());

        AgentTraceSnapshotPojo step = rows.get(0);
        assertEquals("agt_default", step.getAid());
        assertEquals(Integer.valueOf(2), step.getQuestionRound());
        assertEquals(Integer.valueOf(1), step.getStep());
        assertEquals("STEP", step.getSnapshotKind());
        assertEquals("CONTINUE", step.getStatus());
        assertEquals(Integer.valueOf(0), step.getFinished());
        assertNotNull(step.getSnapshotJson());
        assertFalse(step.getSnapshotJson().isEmpty());

        AgentTraceSnapshotPojo roundFinal = rows.get(1);
        assertEquals("ROUND_FINAL", roundFinal.getSnapshotKind());
        assertEquals("NORMAL", roundFinal.getStatus());
        assertEquals(Integer.valueOf(1), roundFinal.getFinished());
    }

    @Test
    void repeatedSnapshotUsesUpsertInsteadOfDuplicating() {
        String memoryId = "trace-" + UUID.randomUUID();

        collector.onSnapshot(
                snapshot(memoryId, 1, "STEP", false, AgentTraceSnapshotStatus.CONTINUE, 500L, 1));
        collector.onSnapshot(
                snapshot(memoryId, 1, "STEP", false, AgentTraceSnapshotStatus.CONTINUE, 640L, 1));

        List<AgentTraceSnapshotPojo> rows = mapper.selectByMemoryId(memoryId);
        assertEquals(1, rows.size());
        assertEquals(Long.valueOf(640L), rows.get(0).getDurationMs());
    }

    private static AgentTraceSnapshot snapshot(
            String memoryId,
            int step,
            String kind,
            boolean finished,
            AgentTraceSnapshotStatus status,
            long durationMs,
            int questionRound) {
        AgentTraceSnapshot snapshot = new AgentTraceSnapshot();
        snapshot.setMemoryId(memoryId);
        snapshot.setQuestionRound(questionRound);
        snapshot.setStep(step);
        snapshot.setSnapshotKind(kind);
        snapshot.setQuestion("hello");
        snapshot.setStartedAt(1_000L);
        snapshot.setFinishedAt(1_000L + durationMs);
        snapshot.setDurationMs(durationMs);
        snapshot.setFinished(finished);
        snapshot.setStatus(status);
        snapshot.getAttributes().put(DesktopTraceMiddleware.EXT_AID, "agt_default");
        return snapshot;
    }
}
