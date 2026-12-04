package cloud.changlu.agentforge.desktop.store;

import cloud.changlu.agentforge.agent.component.memory.store.ChatMemoryStore;
import cloud.changlu.agentforge.agent.component.memory.store.ChatMessageCodec;
import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentMemoryMapper;
import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentMemoryPojo;
import cloud.changlu.agentforge.model.chat.message.ChatMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;

/**
 * SQLite 版 Agent 记忆存储。
 *
 * <p>本类只负责两件事：用 {@link ChatMessageCodec} 做消息列表与 JSON 之间的编解码、决定异常语义。
 * 所有 SQL 都下沉到 {@link AgentMemoryMapper}，与项目中其它 store（如 SqliteAgentInterruptStore）保持一致，
 * 避免在业务类里内联 SQL 造成的列名漂移与重复维护。
 *
 * <p>异常语义分两档：
 *
 * <ul>
 *   <li>默认方法（{@link #getMessages}/{@link #updateMessages}/{@link #deleteMessages}）容错：
 *       失败只记日志，保证对话主流程不因记忆读写抖动而中断；
 *   <li>Strict 方法（{@link #getMessagesStrict}/{@link #replaceMessagesStrict}）向上抛出：
 *       供“复制会话”等要求快照完整的场景，失败时由外层事务整体回滚。
 * </ul>
 */
public class SqliteChatMemoryStore implements ChatMemoryStore {

    private static final Logger log = LoggerFactory.getLogger(SqliteChatMemoryStore.class);
    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String DEFAULT_MEMORY_ID = "default";

    private final AgentMemoryMapper memoryMapper;
    private final ChatMessageCodec codec = new ChatMessageCodec();

    public SqliteChatMemoryStore(AgentMemoryMapper memoryMapper) {
        this.memoryMapper = memoryMapper;
    }

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        try {
            return decode(memoryMapper.selectLatest(memoryIdOf(memoryId)));
        } catch (RuntimeException e) {
            log.warn("failed to load chat memory, memoryId={}", memoryId, e);
            return Collections.emptyList();
        }
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        String id = memoryIdOf(memoryId);
        if (messages == null || messages.isEmpty()) {
            deleteMessages(id);
            return;
        }
        try {
            write(id, codec.encodeAll(messages));
        } catch (RuntimeException e) {
            log.warn("failed to persist chat memory, memoryId={}, size={}", id, messages.size(), e);
        }
    }

    @Override
    public void deleteMessages(Object memoryId) {
        try {
            memoryMapper.deleteByMemoryId(memoryIdOf(memoryId));
        } catch (RuntimeException e) {
            log.warn("failed to delete chat memory, memoryId={}", memoryId, e);
        }
    }

    /**
     * 严格读取：解码或查询失败直接抛出异常。
     *
     * <p>常规 {@link #getMessages(Object)} 是容错语义（失败返回空列表），适合对话主流程；
     * 但“复制会话”要求边界快照准确，若这里也静默返回空列表，会出现接口成功而新会话缺少历史上下文的隐性错误。
     */
    public List<ChatMessage> getMessagesStrict(Object memoryId) {
        return decode(memoryMapper.selectLatest(memoryIdOf(memoryId)));
    }

    /**
     * 严格覆盖写入：任何异常都向上抛出，使外层事务整体回滚。
     *
     * <p>语义与 {@link #updateMessages(Object, List)} 对齐：空列表表示清空该 memory_id 的记录。
     */
    public void replaceMessagesStrict(Object memoryId, List<ChatMessage> messages) {
        String id = memoryIdOf(memoryId);
        if (messages == null || messages.isEmpty()) {
            memoryMapper.deleteByMemoryId(id);
            return;
        }
        write(id, codec.encodeAll(messages));
    }

    /** 执行记忆快照与会话记忆使用同一编码，分支时可直接复制原始 content。 */
    public void replaceEncodedMessagesStrict(Object memoryId, String content) {
        if (content == null || content.trim().isEmpty()) {
            throw new IllegalArgumentException("Agent 记忆快照内容为空");
        }
        write(memoryIdOf(memoryId), content);
    }

    /** 先更新、再按需插入：一条 update 覆盖常态写入，避免每次读一次再写。 */
    private void write(String memoryId, String content) {
        String now = now();
        if (memoryMapper.updateContent(memoryId, content, now) > 0) {
            return;
        }
        AgentMemoryPojo pojo = new AgentMemoryPojo();
        pojo.setMemoryId(memoryId);
        pojo.setContent(content);
        pojo.setCreateTime(now);
        pojo.setModifyTime(now);
        memoryMapper.insert(pojo);
    }

    private List<ChatMessage> decode(AgentMemoryPojo pojo) {
        if (pojo == null || pojo.getContent() == null) {
            return Collections.emptyList();
        }
        return codec.decodeAll(pojo.getContent());
    }

    private static String memoryIdOf(Object memoryId) {
        return memoryId == null ? DEFAULT_MEMORY_ID : String.valueOf(memoryId);
    }

    private static String now() {
        return LocalDateTime.now().format(FORMATTER);
    }
}
