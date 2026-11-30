package cloud.changlu.agentforge.desktop.modules.agent.protocal.processor;

import cloud.changlu.agentforge.desktop.modules.agent.protocal.enums.AgentStreamEventEnums;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;

/** 桌面端会话事件处理器。 */
public final class AgentSessionProcessor {

    private AgentSessionProcessor() {}

    /** 创建会话标题更新事件。 */
    public static StreamEventResponse sessionTitleUpdated(String sessionId, String title) {
        StreamEventResponse event = new StreamEventResponse();
        event.setEvent(AgentStreamEventEnums.EventEnum.SESSION.getCode());
        event.setType(AgentStreamEventEnums.TypeEnum.TITLE.getCode());
        event.setContent(sessionId);
        event.setTitle(title);
        event.setIsFinish(false);
        return event;
    }
}
