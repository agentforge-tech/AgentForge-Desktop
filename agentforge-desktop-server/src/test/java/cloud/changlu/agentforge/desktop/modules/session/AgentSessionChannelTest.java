package cloud.changlu.agentforge.desktop.modules.session;

import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMapper;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMessageMapper;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionMessagePojo;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionPojo;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionChannelTypeEnum;
import cloud.changlu.agentforge.desktop.modules.session.service.AgentSessionService;
import cloud.changlu.agentforge.desktop.modules.session.service.SessionForkMemoryService;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentSessionChannelTest {

    @Test
    void scheduledChatCreatesScheduledChannelSession() {
        AgentSessionPojo created = captureCreatedSession(SessionChannelTypeEnum.SCHEDULED.getCode());
        assertEquals(SessionChannelTypeEnum.SCHEDULED.getCode(), created.getChannelType());
    }

    @Test
    void defaultChatCreatesNormalChannelSession() {
        assertEquals(
                SessionChannelTypeEnum.NORMAL.getCode(),
                captureCreatedSession(null).getChannelType());
        assertEquals(
                SessionChannelTypeEnum.NORMAL.getCode(),
                captureCreatedSession(SessionChannelTypeEnum.NORMAL.getCode()).getChannelType());
    }

    private static AgentSessionPojo captureCreatedSession(Integer channelType) {
        AgentSessionMapper sessionMapper = mock(AgentSessionMapper.class);
        AgentSessionMessageMapper messageMapper = mock(AgentSessionMessageMapper.class);
        when(sessionMapper.selectBySessionIdAndAid(anyString(), anyString())).thenReturn(null);
        doAnswer(
                        invocation -> {
                            ((AgentSessionPojo) invocation.getArgument(0)).setId(1L);
                            return 1;
                        })
                .when(sessionMapper)
                .insert(any(AgentSessionPojo.class));
        when(messageMapper.selectMaxSeqNum(anyLong())).thenReturn(null);
        when(messageMapper.insert(any(AgentSessionMessagePojo.class))).thenReturn(1);

        AgentSessionService service =
                new AgentSessionService(
                        sessionMapper,
                        messageMapper,
                        new ObjectMapper(),
                        mock(SessionForkMemoryService.class));
        service.initChat(
                "agt_default", "sched-1", "定时任务执行", 1L, 1L, null, null, null, channelType);

        ArgumentCaptor<AgentSessionPojo> captor = ArgumentCaptor.forClass(AgentSessionPojo.class);
        verify(sessionMapper).insert(captor.capture());
        assertNotNull(captor.getValue());
        return captor.getValue();
    }
}
