package cloud.changlu.agentforge.desktop.modules.chat.interrupt;

import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.AgentInterruptSnapshot;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.AgentSuspendInfo;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.InterruptRequest;
import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.desktop.modules.chat.context.DesktopAgentContextAccessor;
import cloud.changlu.agentforge.desktop.modules.chat.context.DesktopExecutionContext;
import cloud.changlu.agentforge.model.chat.message.ToolExecutionRequest;
import cloud.changlu.agentforge.service.schedule.tool.approval.ToolApprovalContentEnricher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 将 Framework HITL 回调参数转换为桌面端事件内容，对齐上游 {@code AgentInterruptEventContentFactory}。 */
public class DesktopInterruptEventContentFactory {

    private static final long DESKTOP_SINGLE_USER_ID = 1L;

    private final DesktopAgentContextAccessor contextAccessor;

    /** 通用审批描述增强器（由 agent-tool 模块提供），仅需注入即可对齐 agentx 的审批卡描述。 */
    private final ToolApprovalContentEnricher approvalContentEnricher;

    public DesktopInterruptEventContentFactory(
            DesktopAgentContextAccessor contextAccessor,
            ToolApprovalContentEnricher approvalContentEnricher) {
        this.contextAccessor = contextAccessor;
        this.approvalContentEnricher = approvalContentEnricher;
    }

    public Map<String, Object> requested(
            AgentSuspendInfo suspendInfo, AgentChatContext chatContext) {
        DesktopExecutionContext context = contextAccessor.requireForHitl(chatContext);
        return content(
                context,
                suspendInfo.getBatchId(),
                context.getAiMessageId(),
                "PENDING",
                suspendInfo.getInterrupts());
    }

    public Map<String, Object> snapshot(AgentInterruptSnapshot snapshot, String status) {
        DesktopExecutionContext context = contextAccessor.requireForHitl(snapshot);
        return content(
                context,
                snapshot.getBatchId(),
                context.getAiMessageId(),
                status,
                snapshot.getInterrupts());
    }

    private Map<String, Object> content(
            DesktopExecutionContext context,
            String batchId,
            Long messageId,
            String status,
            List<InterruptRequest> interrupts) {
        List<Map<String, Object>> items = interruptContents(interrupts);
        // 统一补齐定时任务等写工具的审批描述；未命中的中断保持原样。
        approvalContentEnricher.enrichInterrupts(items, DESKTOP_SINGLE_USER_ID, context.getAid());
        Map<String, Object> content = new LinkedHashMap<String, Object>();
        content.put("batchId", batchId);
        content.put("messageId", messageId);
        content.put("status", status);
        content.put("interrupts", items);
        return content;
    }

    private List<Map<String, Object>> interruptContents(List<InterruptRequest> interrupts) {
        List<Map<String, Object>> contents = new ArrayList<Map<String, Object>>();
        if (interrupts != null) {
            for (InterruptRequest interrupt : interrupts) {
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("interruptId", interrupt.getInterruptId());
                item.put("type", interrupt.getType().name());
                item.put("toolRequest", toolRequestContent(interrupt.getToolRequest()));
                item.put("payload", interrupt.getPayload());
                contents.add(item);
            }
        }
        return contents;
    }

    private static Map<String, Object> toolRequestContent(ToolExecutionRequest request) {
        if (request == null) {
            return null;
        }
        Map<String, Object> content = new LinkedHashMap<String, Object>();
        content.put("id", request.id());
        content.put("name", request.name());
        content.put("arguments", request.arguments());
        return content;
    }
}
