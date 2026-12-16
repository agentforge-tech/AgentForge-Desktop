package cloud.changlu.agentforge.desktop.modules.agent.protocal.processor;

import cloud.changlu.agentforge.desktop.modules.agent.protocal.enums.AgentStreamEventEnums;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;

import java.util.Map;

/** 桌面端上下文用量事件处理器。 */
public final class AgentContextUsageProcessor {

    private AgentContextUsageProcessor() {}

    /** 创建每轮 LLM 完成后的上下文用量事件。 */
    public static StreamEventResponse usage(Map<String, Object> content) {
        StreamEventResponse event = new StreamEventResponse();
        event.setEvent(AgentStreamEventEnums.EventEnum.CONTEXT.getCode());
        event.setType(AgentStreamEventEnums.TypeEnum.USAGE.getCode());
        event.setContent(content);
        event.setIsFinish(false);
        return event;
    }
}
