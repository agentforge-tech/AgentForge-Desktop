package cloud.changlu.agentforge.desktop.modules.chat.interrupt;

import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.AgentInterruptSnapshot;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.InterruptBatchStatus;
import cloud.changlu.agentforge.agent.component.governance.interrupt.spi.AgentInterruptStore;
import cloud.changlu.agentforge.desktop.modules.chat.context.DesktopAgentContextAccessor;
import cloud.changlu.agentforge.desktop.modules.chat.context.DesktopExecutionContext;
import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentInterruptSnapshotMapper;
import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentInterruptSnapshotPojo;
import org.springframework.dao.DataAccessException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * SQLite 版 AgentInterruptStore。
 *
 * <p>与上游 {@code MysqlAgentInterruptStore} 语义对齐：归属上下文在 {@code save} 时由执行上下文写入
 * {@code snapshot_json.contextAttributes}；get 不存在报错、claim 以单条 PENDING -> RESUMING 的条件更新完成
 * CAS、complete 幂等、cancel 仅取消 PENDING。快照可跨进程恢复执行。
 */
public final class SqliteAgentInterruptStore implements AgentInterruptStore {

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SqliteAgentInterruptStore.class);
    private final java.util.function.BiConsumer<AgentChatContext, RuntimeException> saveFailure;
    private final AgentInterruptSnapshotMapper mapper;
    private final AgentInterruptSnapshotCodec codec;
    private final DesktopAgentContextAccessor contextAccessor;

    public SqliteAgentInterruptStore(
            AgentInterruptSnapshotMapper mapper,
            AgentInterruptSnapshotCodec codec,
            DesktopAgentContextAccessor contextAccessor,
            java.util.function.BiConsumer<AgentChatContext, RuntimeException> saveFailure) {
        this.saveFailure = saveFailure;
        this.mapper = mapper;
        this.codec = codec;
        this.contextAccessor = contextAccessor;
    }

    @Override
    public void save(AgentInterruptSnapshot snapshot, AgentChatContext context) {
        if (snapshot == null) {
            throw new IllegalArgumentException("interrupt snapshot must not be null");
        }
        try {
            DesktopExecutionContext owner = contextAccessor.requireForHitl(context);
            persist(snapshot.withContextAttributes(contextAccessor.toSnapshotAttributes(owner)));
            log.info("审批已保存, memoryId={}, messageId={}, executionId={}, batchId={}, step={}",
                    snapshot.getMemoryId(), owner.getAiMessageId(), snapshot.getSourceExecutionId(),
                    snapshot.getBatchId(), snapshot.getStep());
        } catch (RuntimeException failure) {
            // 模型完成回调可能吞掉 preflight 异常，在进入框架回调边界前记录并收口。
            log.error("审批保存失败, memoryId={}, executionId={}, batchId={}, step={}",
                    snapshot.getMemoryId(), snapshot.getSourceExecutionId(),
                    snapshot.getBatchId(), snapshot.getStep(), failure);
            try {
                saveFailure.accept(context, failure);
            } catch (RuntimeException secondary) {
                failure.addSuppressed(secondary);
                log.error("审批失败收口异常, batchId={}", snapshot.getBatchId(), secondary);
            }
            throw failure;
        }
    }

    private void persist(AgentInterruptSnapshot snapshot) {
        String batchId = snapshot.getBatchId();
        String now = now();
        AgentInterruptSnapshotPojo pojo = new AgentInterruptSnapshotPojo();
        pojo.setBatchId(batchId);
        pojo.setMemoryId(codec.memoryId(snapshot.getMemoryId()));
        pojo.setSourceExecutionId(snapshot.getSourceExecutionId());
        pojo.setStep(snapshot.getStep());
        pojo.setStatus(snapshot.getStatus().name());
        pojo.setSchemaVersion(codec.schemaVersion());
        pojo.setSnapshotJson(codec.encode(snapshot));
        pojo.setVersion(0L);
        pojo.setCreateTime(now);
        pojo.setModifyTime(now);
        try {
            mapper.insert(pojo);
        } catch (DataAccessException e) {
            if (isDuplicateKey(e)) {
                throw new IllegalStateException("interrupt batch already exists: " + batchId, e);
            }
            throw e;
        }
    }

    @Override
    public AgentInterruptSnapshot get(String batchId) {
        AgentInterruptSnapshotPojo pojo = mapper.selectByBatchId(batchId);
        if (pojo == null) {
            throw new IllegalArgumentException("interrupt batch not found: " + batchId);
        }
        return codec.decode(pojo);
    }

    @Override
    public void claim(String batchId) {
        if (mapper.claim(batchId, now()) == 1) {
            return;
        }
        AgentInterruptSnapshotPojo current = mapper.selectByBatchId(batchId);
        if (current == null) {
            throw new IllegalArgumentException("interrupt batch not found: " + batchId);
        }
        InterruptBatchStatus status = codec.status(current.getStatus(), batchId);
        if (status == InterruptBatchStatus.COMPLETED) {
            throw new IllegalStateException("interrupt batch already completed: " + batchId);
        }
        if (status == InterruptBatchStatus.RESUMING) {
            throw new IllegalStateException("interrupt batch is being resumed: " + batchId);
        }
        if (status == InterruptBatchStatus.CANCELLED) {
            throw new IllegalStateException("interrupt batch already cancelled: " + batchId);
        }
        throw new IllegalStateException(
                "interrupt batch claim conflict, status=" + status + ", batch=" + batchId);
    }

    @Override
    public void complete(String batchId) {
        mapper.complete(batchId, now());
    }

    @Override
    public AgentInterruptSnapshot cancelPendingByMemoryId(Object memoryId) {
        AgentInterruptSnapshotPojo current =
                mapper.selectPendingByMemoryId(codec.memoryId(memoryId));
        if (current == null || mapper.cancel(current.getBatchId(), now()) != 1) {
            return null;
        }
        current.setStatus(InterruptBatchStatus.CANCELLED.name());
        return codec.decode(current);
    }

    private static boolean isDuplicateKey(Throwable error) {
        Throwable current = error;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String lower = message.toLowerCase();
                if (lower.contains("unique constraint failed")
                        || lower.contains("duplicate entry")
                        || lower.contains("duplicate key")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private static String now() {
        return LocalDateTime.now().format(FORMATTER);
    }
}
