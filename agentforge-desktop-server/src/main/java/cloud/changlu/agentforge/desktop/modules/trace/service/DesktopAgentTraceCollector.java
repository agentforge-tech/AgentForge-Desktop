package cloud.changlu.agentforge.desktop.modules.trace.service;

import cloud.changlu.agentforge.agent.extend.middlewares.trace.AgentTraceCollector;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.domain.AgentTraceSnapshot;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.domain.AgentTraceSnapshotStatus;
import cloud.changlu.agentforge.desktop.modules.trace.dao.AgentTraceSnapshotMapper;
import cloud.changlu.agentforge.desktop.modules.trace.domain.AgentTraceSnapshotPojo;
import cloud.changlu.agentforge.desktop.modules.trace.middleware.DesktopTraceMiddleware;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 桌面端链路追踪快照记录器。
 *
 * <p>把 {@code AgentTraceMiddleware} 产出的 {@link AgentTraceSnapshot} 幂等写入本地 SQLite。
 * 作为观测旁路，任何异常都只记日志，绝不影响 Agent 主流程。
 */
@Component
public class DesktopAgentTraceCollector implements AgentTraceCollector {

    private static final Logger log = LoggerFactory.getLogger(DesktopAgentTraceCollector.class);

    private final AgentTraceSnapshotMapper mapper;
    private final ObjectMapper objectMapper;

    public DesktopAgentTraceCollector(AgentTraceSnapshotMapper mapper, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onSnapshot(AgentTraceSnapshot snapshot) {
        if (snapshot == null || snapshot.getMemoryId() == null) {
            return;
        }
        try {
            AgentTraceSnapshotPojo pojo = new AgentTraceSnapshotPojo();
            pojo.setMemoryId(snapshot.getMemoryId());
            pojo.setAid(resolveAid(snapshot));
            pojo.setQuestionRound(snapshot.getQuestionRound());
            pojo.setStep(snapshot.getStep());
            pojo.setSnapshotKind(snapshot.getSnapshotKind());
            pojo.setStartedAt(snapshot.getStartedAt());
            pojo.setFinishedAt(snapshot.getFinishedAt());
            pojo.setDurationMs(snapshot.getDurationMs());
            pojo.setModelDurationMs(snapshot.getModelDurationMs());
            pojo.setToolDurationMs(snapshot.getToolDurationMs());
            pojo.setInputTokens(snapshot.getInputTokens());
            pojo.setOutputTokens(snapshot.getOutputTokens());
            pojo.setTotalTokens(snapshot.getTotalTokens());
            pojo.setCachedTokens(snapshot.getCachedTokens());
            pojo.setFinished(snapshot.isFinished() ? 1 : 0);
            pojo.setStatus(
                    snapshot.getStatus() == null
                            ? AgentTraceSnapshotStatus.CONTINUE.name()
                            : snapshot.getStatus().name());
            pojo.setError(snapshot.getError());
            pojo.setSnapshotJson(objectMapper.writeValueAsString(snapshot));
            mapper.upsert(pojo);
        } catch (Exception e) {
            log.warn(
                    "persist agent trace failed, memoryId={}, step={}, kind={}",
                    snapshot.getMemoryId(),
                    snapshot.getStep(),
                    snapshot.getSnapshotKind(),
                    e);
        }
    }

    private String resolveAid(AgentTraceSnapshot snapshot) {
        Object aid =
                snapshot.getAttributes() == null
                        ? null
                        : snapshot.getAttributes().get(DesktopTraceMiddleware.EXT_AID);
        return aid == null ? "" : String.valueOf(aid);
    }
}
