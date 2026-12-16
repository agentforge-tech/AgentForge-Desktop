package cloud.changlu.agentforge.desktop.modules.agent.protocal.processor;

import cloud.changlu.agentforge.desktop.modules.agent.protocal.enums.AgentStreamEventEnums;
import cloud.changlu.agentforge.desktop.modules.preview.domain.PreviewArtifact;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;

import java.util.List;

/** 桌面端资源产物预览事件处理器。 */
public final class AgentPreviewProcessor {

    private AgentPreviewProcessor() {}

    /** 创建本次对话涉及的资源产物列表事件。 */
    public static StreamEventResponse resourceArtifacts(List<PreviewArtifact> artifacts) {
        StreamEventResponse event = new StreamEventResponse();
        event.setEvent(AgentStreamEventEnums.EventEnum.PREVIEW.getCode());
        event.setType(AgentStreamEventEnums.TypeEnum.RESOURCE.getCode());
        event.setContent(artifacts);
        event.setIsFinish(true);
        return event;
    }
}
