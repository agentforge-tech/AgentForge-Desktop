package cloud.changlu.agentforge.desktop.modules.session;

import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentMemoryMapper;
import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentMemoryPojo;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMapper;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionPojo;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionMemoryExportVo;
import cloud.changlu.agentforge.desktop.modules.session.service.SessionMemoryExportService;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SessionMemoryExportServiceTest {

    @Test
    void exportsLatestMemorySnapshotForSessionUuid() {
        AgentSessionMapper sessionMapper = mock(AgentSessionMapper.class);
        AgentMemoryMapper memoryMapper = mock(AgentMemoryMapper.class);
        AgentSessionPojo session = new AgentSessionPojo();
        session.setId(10L);
        session.setSessionId("uuid-10");
        session.setTitle("导出测试");
        when(sessionMapper.selectById(10L)).thenReturn(session);
        AgentMemoryPojo memory = new AgentMemoryPojo();
        memory.setMemoryId("uuid-10");
        memory.setContent("[{\"type\":\"SYSTEM\",\"text\":\"hi\"}]");
        memory.setModifyTime("2026-12-29 10:00:00");
        when(memoryMapper.selectLatest("uuid-10")).thenReturn(memory);

        SessionMemoryExportVo vo =
                new SessionMemoryExportService(sessionMapper, memoryMapper).export(10L);

        assertEquals("uuid-10", vo.getSessionId());
        assertEquals("导出测试", vo.getTitle());
        assertEquals("[{\"type\":\"SYSTEM\",\"text\":\"hi\"}]", vo.getContent());
        assertEquals("2026-12-29 10:00:00", vo.getModifyTime());
    }

    @Test
    void rejectsMissingSessionOrMemory() {
        AgentSessionMapper sessionMapper = mock(AgentSessionMapper.class);
        AgentMemoryMapper memoryMapper = mock(AgentMemoryMapper.class);
        SessionMemoryExportService service =
                new SessionMemoryExportService(sessionMapper, memoryMapper);

        assertThrows(IllegalArgumentException.class, () -> service.export(null));
        when(sessionMapper.selectById(99L)).thenReturn(null);
        assertThrows(IllegalArgumentException.class, () -> service.export(99L));

        AgentSessionPojo session = new AgentSessionPojo();
        session.setId(11L);
        session.setSessionId("uuid-11");
        when(sessionMapper.selectById(11L)).thenReturn(session);
        when(memoryMapper.selectLatest("uuid-11")).thenReturn(null);
        assertThrows(IllegalArgumentException.class, () -> service.export(11L));
    }
}
