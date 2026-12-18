package cloud.changlu.agentforge.desktop.modules.account.agent.tools.knowledge;

import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformResourcePromptProvider;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformToolContext;
import cloud.changlu.agentforge.model.tool.P;
import cloud.changlu.agentforge.model.tool.Tool;

import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.KnowledgeSearchReq;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopKnowledgeClient;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 知识库检索 Tool，直接调用平台知识库能力 SDK。 */
public final class PlatformKnowledgeTool implements PlatformResourcePromptProvider {
    private final IDesktopKnowledgeClient client;
    private final PlatformToolContext context;
    private final Set<Long> allowedKnowledgeIds;
    private final List<Long> orderedKnowledgeIds;
    private final Map<Long, String> knowledgeNames;

    /** 只允许检索当前 Agent 已绑定的知识库。 */
    public PlatformKnowledgeTool(
            IDesktopKnowledgeClient client,
            PlatformToolContext context,
            List<Long> allowedKnowledgeIds) {
        this(client, context, allowedKnowledgeIds, null);
    }

    /** 带知识库名称信息构造，名称用于生成本工具的系统提示词。 */
    public PlatformKnowledgeTool(
            IDesktopKnowledgeClient client,
            PlatformToolContext context,
            List<Long> allowedKnowledgeIds,
            Map<Long, String> knowledgeNames) {
        this.client = client;
        this.context = context;
        this.allowedKnowledgeIds =
                allowedKnowledgeIds == null
                        ? new HashSet<Long>()
                        : new HashSet<Long>(allowedKnowledgeIds);
        this.orderedKnowledgeIds =
                allowedKnowledgeIds == null
                        ? new java.util.ArrayList<Long>()
                        : new java.util.ArrayList<Long>(allowedKnowledgeIds);
        this.knowledgeNames =
                knowledgeNames == null
                        ? new LinkedHashMap<Long, String>()
                        : new LinkedHashMap<Long, String>(knowledgeNames);
    }

    /** 知识库检索入口，知识库 ID 使用本地绑定列表做白名单校验。 */
    @Tool(
            name = "platform_knowledge_search",
            value =
                    "搜索当前 Agent 已绑定的知识库文档，支持按名称、关键词查询，返回相关文档片段和引用信息。"
                            + "主要用途：1. 查找特定主题文档；2. 获取目标文档内容。"
                            + "使用前需从当前可用的知识库列表中选择 knowledgeId。")
    public String searchKnowledgeDocuments(
            @P(value = "知识库ID，必须从当前 Agent 已绑定的知识库中选择", required = true) Long knowledgeId,
            @P(value = "搜索问题或关键词，需包含文档名称或核心内容描述（如'产品使用手册'、'用户注册流程'）", required = true)
                    String question) {
        if (!allowedKnowledgeIds.contains(knowledgeId)) {
            throw new IllegalArgumentException("知识库未绑定: " + knowledgeId);
        }
        KnowledgeSearchReq req = new KnowledgeSearchReq();
        req.knowledgeId = knowledgeId;
        req.question = question;
        return client.search(req).content;
    }

    /** 参考平台 KnowledgesTool.combineSystemPrompt 生成知识库能力提示词。 */
    @Override
    public String platformSystemPrompt() {
        if (orderedKnowledgeIds.isEmpty()) return "";
        StringBuilder knowledgeInfo = new StringBuilder();
        for (Long id : orderedKnowledgeIds) {
            String name = knowledgeNames.get(id);
            knowledgeInfo.append(
                    String.format("- 知识库ID: %d, 名称: %s%n", id, name == null ? "知识库" + id : name));
        }
        return "\n\n# 内置语雀知识库\n"
                + "当前支持 Agent 关联多知识库\n\n"
                + "## **当前可用的知识库列表**：\n"
                + knowledgeInfo
                + "\n## 系统内置语雀知识库工具\n"
                + "你具备知识库检索能力的工具，如果当前现有非系统内置工具无法检索到的信息可以尝试去使用知识库工具进行检索。\n"
                + "1. 【platform_knowledge_search】\n"
                + "   - 功能：搜索指定内置知识库文档，返回相关文档片段和引用信息\n"
                + "   - 使用场景：查找特定主题的文档、获取目标文档内容\n"
                + "   - 关键参数：knowledgeId（必须从当前可用的知识库列表中选择）、question（搜索问题或关键词）\n\n"
                + "## 重要交互原则（知识库检索模式）：\n"
                + "1. 根据用户问题内容和知识库名称，智能判断应该查询哪个知识库；无法确定时可询问用户需要查询哪个知识库\n"
                + "2. 多步骤操作需提前说明\n"
                + "3. 结果呈现需分段：优先展示摘要→询问是否需要完整内容→根据用户选择提供详情\n\n"
                + "## 知识库查询响应规范：\n"
                + "- 所有信息必须来自工具查询结果，禁止虚构内容\n"
                + "- 引用文档时必须包含来源与真实链接，请勿在回答中暴露内部标识\n"
                + "- 未找到信息时需回复：\"暂未查找到相关文档，建议确认名称或提供更多关键词\"\n";
    }
}
