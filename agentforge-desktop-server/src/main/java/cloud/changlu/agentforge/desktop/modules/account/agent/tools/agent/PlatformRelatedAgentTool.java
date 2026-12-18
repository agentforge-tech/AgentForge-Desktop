package cloud.changlu.agentforge.desktop.modules.account.agent.tools.agent;

import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformResourcePromptProvider;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformToolContext;
import cloud.changlu.agentforge.model.tool.P;
import cloud.changlu.agentforge.model.tool.Tool;

import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.AgentTalkReq;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.RelatedAgent;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.RelatedAgentReply;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopAgentClient;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 关联 Agent Tool，直接调用平台关联 Agent 能力 SDK。 */
public final class PlatformRelatedAgentTool implements PlatformResourcePromptProvider {
    private final IDesktopAgentClient client;
    private final PlatformToolContext context;
    private final Set<String> allowedAids;
    private final List<String> orderedAids;
    private final Map<String, RelatedAgent> agentDetails;

    /** 只允许访问当前 Agent 已绑定的关联 Agent。 */
    public PlatformRelatedAgentTool(
            IDesktopAgentClient client, PlatformToolContext context, List<String> allowedAids) {
        this(client, context, allowedAids, null);
    }

    /** 带关联 Agent 详情构造，详情用于生成本工具的系统提示词。 */
    public PlatformRelatedAgentTool(
            IDesktopAgentClient client,
            PlatformToolContext context,
            List<String> allowedAids,
            Map<String, RelatedAgent> agentDetails) {
        this.client = client;
        this.context = context;
        this.allowedAids =
                allowedAids == null ? new HashSet<String>() : new HashSet<String>(allowedAids);
        this.orderedAids =
                allowedAids == null ? new ArrayList<String>() : new ArrayList<String>(allowedAids);
        this.agentDetails =
                agentDetails == null
                        ? new LinkedHashMap<String, RelatedAgent>()
                        : new LinkedHashMap<String, RelatedAgent>(agentDetails);
    }

    /** 获取关联 Agent 的职责、能力和使用说明。 */
    @Tool(
            name = "platform_agent_detail",
            value = "获取当前可对接发布Agent的详细说明。适用于先了解某个关联Agent的定位、能力边界、知识库和插件配置，再决定是否调用。")
    public String detail(
            @P(value = "关联Agent的aid，必须从当前可用关联Agent列表中选择", required = true) String aid) {
        checkAllowed(aid);
        RelatedAgent agent = client.detail(aid);
        if (agent == null) return "";
        return String.format("aid: %s\n名称: %s\n描述: %s", agent.aid, agent.name, agent.description);
    }

    /** 将问题转交给关联 Agent，并返回其最终回答与子会话 ID。 */
    @Tool(
            name = "platform_agent_talk",
            value =
                    "把当前问题转交给指定的关联发布Agent处理，并返回该Agent的最终回答。"
                            + "适用于当前Agent能力不足、需要调用专门Agent完成任务时。"
                            + "返回结果包含子会话ID；若需继续追问同一子Agent，请把上次返回的 sessionId 一并传入以保持多轮上下文。")
    public String talk(
            @P(value = "关联Agent的aid，必须从当前可用关联Agent列表中选择", required = true) String aid,
            @P(value = "要转交给该Agent的完整问题，需包含必要上下文", required = true) String message,
            @P(value = "子会话ID，用于多轮追问；首次调用可不传，后续追问传入上次返回的 sessionId", required = false)
                    String sessionId) {
        checkAllowed(aid);
        AgentTalkReq req = new AgentTalkReq();
        req.aid = aid;
        req.message = message;
        if (sessionId != null && !sessionId.trim().isEmpty()) {
            req.sessionId = sessionId.trim();
        }
        RelatedAgentReply reply = client.talk(req);
        if (reply == null) return "";
        String answer = reply.answer == null ? "" : reply.answer;
        String replySessionId = reply.sessionId == null ? "" : reply.sessionId.trim();
        if (replySessionId.isEmpty()) return answer;
        return answer + "\n\n[子会话ID: " + replySessionId + "（继续追问同一子Agent时可传入该 sessionId）]";
    }

    /** 参考平台 RelAgentsTool.combineSystemPrompt 生成关联 Agent 能力提示词。 */
    @Override
    public String platformSystemPrompt() {
        if (orderedAids.isEmpty()) return "";
        StringBuilder agentInfo = new StringBuilder();
        for (String aid : orderedAids) {
            RelatedAgent detail = agentDetails.get(aid);
            String name =
                    detail == null || detail.name == null || detail.name.trim().isEmpty()
                            ? "未知Agent"
                            : detail.name;
            String description =
                    detail == null
                                    || detail.description == null
                                    || detail.description.trim().isEmpty()
                            ? "暂无描述"
                            : detail.description;
            agentInfo.append(String.format("- aid: %s, 名称: %s, 描述: %s%n", aid, name, description));
        }
        return "\n\n# 内置关联发布Agent\n"
                + "当前Agent已挂接以下可直接协作的发布Agent：\n"
                + agentInfo
                + "\n## 系统内置关联Agent工具\n"
                + "你可以在确认当前问题更适合由其他专业Agent处理时，使用以下工具：\n"
                + "1. 【platform_agent_detail】\n"
                + "   - 功能：查看指定关联Agent的详细说明\n"
                + "   - 使用场景：判断该Agent是否适合处理当前任务，了解其职责边界\n"
                + "2. 【platform_agent_talk】\n"
                + "   - 功能：将问题转交给指定关联Agent，并返回对方Agent的最终回答\n"
                + "   - 使用场景：当前Agent能力不足、需要调用专门Agent完成任务\n\n"
                + "## 关联Agent协作原则：\n"
                + "1. 只能调用当前配置中已挂接的aid，禁止虚构或猜测其他aid\n"
                + "2. 调用 platform_agent_talk 前，优先结合当前问题判断目标Agent是否匹配；不明确时，可先调用 platform_agent_detail\n"
                + "3. 转交问题时，请补齐必要上下文，避免只传递片段式指令\n"
                + "4. 若关联Agent返回结果，应基于其结果继续完成当前回复，不要暴露内部工具调用细节\n"
                + "5. 多轮追问同一关联Agent时，请把上次 platform_agent_talk 返回的子会话ID作为 sessionId 传入，以保持上下文连续\n";
    }

    private void checkAllowed(String aid) {
        if (!allowedAids.contains(aid)) {
            throw new IllegalArgumentException("关联 Agent 未绑定: " + aid);
        }
    }
}
