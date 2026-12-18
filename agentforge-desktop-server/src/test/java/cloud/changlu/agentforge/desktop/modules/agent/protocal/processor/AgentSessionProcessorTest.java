package cloud.changlu.agentforge.desktop.modules.agent.protocal.processor;

import cloud.changlu.agentforge.desktop.modules.agent.protocal.enums.AgentStreamEventEnums;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentSessionProcessorTest {

    @Test
    void buildsSessionTitleEventFromDesktopProtocolExtension() {
        StreamEventResponse event =
                AgentSessionProcessor.sessionTitleUpdated("session-1", "修复登录接口");

        assertEquals(AgentStreamEventEnums.EventEnum.SESSION.getCode(), event.getEvent());
        assertEquals(AgentStreamEventEnums.TypeEnum.TITLE.getCode(), event.getType());
        assertEquals("session-1", event.getContent());
        assertEquals("修复登录接口", event.getTitle());
        assertTrue(
                AgentStreamEventEnums.EventEnum.SESSION.supports(
                        AgentStreamEventEnums.TypeEnum.TITLE));
    }
}
