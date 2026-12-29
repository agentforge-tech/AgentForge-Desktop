package cloud.changlu.agentforge.desktop.modules.session.service;

import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentMemoryMapper;
import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentMemoryPojo;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMapper;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionPojo;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionMemoryExportVo;

import org.springframework.stereotype.Service;

/** 读取会话对应的 ai_agent_memory 记忆快照，供前端导出为 JSON 文件。 */
@Service
public class SessionMemoryExportService {

    private final AgentSessionMapper sessionMapper;
    private final AgentMemoryMapper memoryMapper;

    public SessionMemoryExportService(
            AgentSessionMapper sessionMapper, AgentMemoryMapper memoryMapper) {
        this.sessionMapper = sessionMapper;
        this.memoryMapper = memoryMapper;
    }

    /**
     * 按会话主键读取最新一条记忆快照。
     *
     * <p>会话主键用于定位 {@code ai_agent_session}，其 UUID（{@code session_id}）即 {@code
     * ai_agent_memory.memory_id}。记忆不存在时抛出参数异常，由全局异常处理返回可读提示。
     */
    public SessionMemoryExportVo export(Long sessionId) {
        if (sessionId == null) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        AgentSessionPojo session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new IllegalArgumentException("会话不存在或已被删除");
        }
        String memoryId = session.getSessionId();
        if (memoryId == null || memoryId.trim().isEmpty()) {
            throw new IllegalArgumentException("会话缺少会话标识，无法导出");
        }
        String resolvedMemoryId = memoryId.trim();
        AgentMemoryPojo memory = memoryMapper.selectLatest(resolvedMemoryId);
        if (memory == null
                || memory.getContent() == null
                || memory.getContent().trim().isEmpty()) {
            throw new IllegalArgumentException("该会话暂无可导出的会话记忆");
        }
        SessionMemoryExportVo vo = new SessionMemoryExportVo();
        vo.setSessionId(resolvedMemoryId);
        vo.setTitle(session.getTitle());
        vo.setContent(memory.getContent());
        vo.setModifyTime(memory.getModifyTime());
        return vo;
    }
}
