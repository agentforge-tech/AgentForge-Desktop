package cloud.changlu.agentforge.desktop.modules.account.agent.tools;

import cloud.changlu.agentforge.agent.component.tool.local.LocalToolFactory;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.agent.PlatformRelatedAgentTool;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformResourcePromptProvider;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformToolContext;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.knowledge.PlatformKnowledgeTool;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.mcp.PlatformMcpTool;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.plugin.PlatformPluginMethodTool;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.AgentConfig;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformAgentBinding;
import cloud.changlu.agentforge.model.tool.ToolExecutor;
import cloud.changlu.agentforge.model.tool.spec.ToolParameters;
import cloud.changlu.agentforge.model.tool.spec.ToolSpecification;

import com.dtstack.ai.chat.sdk.SdkClientFactory;
import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ResourceQueryReq;
import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ToolDescribeReq;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopAgentConfigVo;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.KnowledgeOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.RelatedAgent;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.SelectionPage;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.ToolDescriptor;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopAgentClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopKnowledgeClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopMcpClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopPluginClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopResourceCatalogClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopResourceToolClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 将平台资源配置装配为 AgentForge Tool。 */
@Component
public class PlatformResourceToolAssembler {
    private static final Logger log = LoggerFactory.getLogger(PlatformResourceToolAssembler.class);

    private final ObjectMapper objectMapper;

    public PlatformResourceToolAssembler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 平台资源工具装配结果：工具映射 + 各资源工具自带的系统提示词汇总。 */
    public static final class PlatformToolAssembly {
        private final Map<ToolSpecification, ToolExecutor> tools;
        private final String systemPrompt;

        PlatformToolAssembly(Map<ToolSpecification, ToolExecutor> tools, String systemPrompt) {
            this.tools = tools;
            this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
        }

        public Map<ToolSpecification, ToolExecutor> getTools() {
            return tools;
        }

        public String getSystemPrompt() {
            return systemPrompt;
        }
    }

    /**
     * 将本地 platformAgentBinding 装配为 AgentForge Tool。
     *
     * <p>知识库和关联 Agent 使用 @Tool 注解；插件与 MCP 使用平台返回的 Tool 描述动态注册。 任一动态描述获取失败时只跳过对应能力，不影响本地 Agent 启动。
     */
    public Map<ToolSpecification, ToolExecutor> assemble(
            AgentConfig agent, PlatformToolContext context) {
        return assembleToolAssembly(agent, context).getTools();
    }

    /** 装配平台资源工具并汇总各自提示词：每个平台资源 Tool 自行提供系统提示词片段， 在此统一收集拼接，避免提示词散落在装配器中。 */
    public PlatformToolAssembly assembleToolAssembly(
            AgentConfig agent, PlatformToolContext context) {
        // 1. 前置校验：必须已绑定平台资源、请求携带平台 JWT 且配置了后台地址，否则直接降级为空装配。
        PlatformAgentBinding binding = agent == null ? null : agent.platformAgentBinding;
        if (binding == null
                || context == null
                || context.getToken() == null
                || context.getToken().trim().isEmpty()
                || context.getBaseUrl() == null
                || context.getBaseUrl().trim().isEmpty()) {
            return new PlatformToolAssembly(Collections.emptyMap(), "");
        }

        // 2. 以当前请求的 JWT 构建统一 SDK 工厂，后续所有平台资源调用共享该上下文。
        SdkClientFactory factory =
                SdkClientFactory.builder()
                        .baseUrl(context.getBaseUrl())
                        .token(context.getToken())
                        .buildFactory();

        Map<ToolSpecification, ToolExecutor> result =
                new LinkedHashMap<ToolSpecification, ToolExecutor>();
        List<Object> annotatedTools = new ArrayList<Object>();
        StringBuilder prompt = new StringBuilder();

        // 3. 知识库：解析绑定知识库名称 → 构建注解式 Tool → 收集该 Tool 自带的提示词。
        if (binding.knowledgeIds != null && !binding.knowledgeIds.isEmpty()) {
            IDesktopKnowledgeClient knowledgeClient = factory.build(IDesktopKnowledgeClient.class);
            Map<Long, String> knowledgeNames = resolveKnowledgeNames(binding, factory);
            PlatformKnowledgeTool tool =
                    new PlatformKnowledgeTool(
                            knowledgeClient, context, binding.knowledgeIds, knowledgeNames);
            annotatedTools.add(tool);
            appendPrompt(tool, prompt);
        }
        // 4. 关联 Agent：解析绑定 Agent 详情 → 构建注解式 Tool → 收集该 Tool 自带的提示词。
        if (binding.relAgentAids != null && !binding.relAgentAids.isEmpty()) {
            IDesktopAgentClient agentClient = factory.build(IDesktopAgentClient.class);
            Map<String, RelatedAgent> agentDetails = resolveAgentDetails(binding, agentClient);
            PlatformRelatedAgentTool tool =
                    new PlatformRelatedAgentTool(
                            agentClient, context, binding.relAgentAids, agentDetails);
            annotatedTools.add(tool);
            appendPrompt(tool, prompt);
        }
        // 5. 注解式 Tool（@Tool 注解声明）统一转换为 AgentForge 可注册的工具映射。
        if (!annotatedTools.isEmpty()) {
            result.putAll(LocalToolFactory.buildLocalTools(annotatedTools));
        }

        // 6. 插件与 MCP：由平台按绑定资源下发 Tool 描述，逐条注册为描述驱动的动态 Tool；
        //    描述拉取失败只跳过动态能力，不阻塞本地 Agent 启动。
        try {
            IDesktopResourceToolClient descriptorClient =
                    factory.build(IDesktopResourceToolClient.class);
            List<ToolDescriptor> descriptors =
                    descriptorClient.listToolDescriptors(toDescribeReq(binding, context));
            if (descriptors != null) {
                IDesktopPluginClient pluginClient = factory.build(IDesktopPluginClient.class);
                IDesktopMcpClient mcpClient = factory.build(IDesktopMcpClient.class);
                for (ToolDescriptor descriptor : descriptors) {
                    addDynamicTool(result, descriptor, pluginClient, mcpClient, context, prompt);
                }
            }
        } catch (Exception e) {
            log.warn("加载平台资源 Tool 描述失败，已跳过动态插件/MCP 工具: {}", e.getMessage());
        }
        // 7. 汇总工具映射与全部资源工具提示词，交由运行时一次性注入 Agent。
        return new PlatformToolAssembly(result, prompt.toString());
    }

    /** 查询绑定知识库名称，供知识库 Tool 生成提示词；失败时返回空映射。 */
    private Map<Long, String> resolveKnowledgeNames(
            PlatformAgentBinding binding, SdkClientFactory factory) {
        Map<Long, String> names = new LinkedHashMap<Long, String>();
        try {
            ResourceQueryReq query = new ResourceQueryReq();
            query.currentPage = 1;
            query.pageSize = Math.min(100, Math.max(binding.knowledgeIds.size(), 12));
            query.filter = "selected";
            query.selectedIds = new ArrayList<Long>(binding.knowledgeIds);
            SelectionPage<KnowledgeOption> page =
                    factory.build(IDesktopResourceCatalogClient.class).queryKnowledge(query);
            if (page != null && page.data != null) {
                for (KnowledgeOption option : page.data) {
                    if (option != null && option.id != null) {
                        names.put(option.id, option.name);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("加载平台知识库名称失败，提示词将使用 ID 展示: {}", e.getMessage());
        }
        return names;
    }

    /** 查询绑定关联 Agent 详情，供关联 Agent Tool 生成提示词；失败项保持空。 */
    private Map<String, RelatedAgent> resolveAgentDetails(
            PlatformAgentBinding binding, IDesktopAgentClient agentClient) {
        Map<String, RelatedAgent> details = new LinkedHashMap<String, RelatedAgent>();
        if (binding.relAgentAids == null) return details;
        for (String aid : binding.relAgentAids) {
            try {
                RelatedAgent detail = agentClient.detail(aid);
                if (detail != null) {
                    details.put(aid, detail);
                }
            } catch (Exception e) {
                log.warn("加载关联 Agent 详情失败 aid={}: {}", aid, e.getMessage());
            }
        }
        return details;
    }

    private static void appendPrompt(Object tool, StringBuilder prompt) {
        if (!(tool instanceof PlatformResourcePromptProvider)) return;
        String text = ((PlatformResourcePromptProvider) tool).platformSystemPrompt();
        if (text != null && !text.isEmpty()) {
            prompt.append(text);
        }
    }

    /** 根据平台 Tool 描述创建插件或 MCP 动态 Tool。 */
    private void addDynamicTool(
            Map<ToolSpecification, ToolExecutor> result,
            ToolDescriptor descriptor,
            IDesktopPluginClient pluginClient,
            IDesktopMcpClient mcpClient,
            PlatformToolContext context,
            StringBuilder prompt) {
        if (descriptor == null || descriptor.toolName == null) return;
        ToolSpecification spec =
                ToolSpecification.builder()
                        .name(descriptor.toolName)
                        .description(descriptor.description)
                        .parameters(ToolParameters.from(descriptor.inputSchema))
                        .build();
        if ("PLUGIN".equalsIgnoreCase(descriptor.kind)) {
            PlatformPluginMethodTool tool =
                    new PlatformPluginMethodTool(
                            pluginClient, context, objectMapper, descriptor, spec);
            result.put(spec, tool);
            appendPrompt(tool, prompt);
        } else if ("MCP".equalsIgnoreCase(descriptor.kind)) {
            PlatformMcpTool tool =
                    new PlatformMcpTool(mcpClient, context, objectMapper, descriptor, spec);
            result.put(spec, tool);
            appendPrompt(tool, prompt);
        }
    }

    /** 将本地绑定快照转换为平台 Tool 描述请求。 */
    private ToolDescribeReq toDescribeReq(
            PlatformAgentBinding binding, PlatformToolContext context) {
        ToolDescribeReq req = new ToolDescribeReq();
        req.configAid = binding.configAid;
        req.configVersion = binding.configVersion;
        DesktopAgentConfigVo.ResourceConfig config = new DesktopAgentConfigVo.ResourceConfig();
        config.knowledgeIds =
                binding.knowledgeIds == null
                        ? new ArrayList<Long>()
                        : new ArrayList<Long>(binding.knowledgeIds);
        config.relAgentConfig.relAgentAids =
                binding.relAgentAids == null
                        ? new ArrayList<String>()
                        : new ArrayList<String>(binding.relAgentAids);
        if (binding.plugins != null) {
            for (cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformPluginBinding
                    plugin : binding.plugins) {
                if (plugin == null || plugin.pluginId == null) continue;
                DesktopAgentConfigVo.PluginBinding item = new DesktopAgentConfigVo.PluginBinding();
                item.pluginId = plugin.pluginId;
                item.pluginMethodIds =
                        plugin.pluginMethodIds == null
                                ? new Long[0]
                                : plugin.pluginMethodIds.toArray(new Long[0]);
                config.skillConfig.plugins.add(item);
            }
        }
        if (binding.mcpPlugins != null) {
            for (cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformMcpBinding mcp :
                    binding.mcpPlugins) {
                if (mcp == null || mcp.pluginId == null) continue;
                DesktopAgentConfigVo.McpBinding item = new DesktopAgentConfigVo.McpBinding();
                item.pluginId = mcp.pluginId;
                item.serverIds =
                        mcp.serverIds == null ? new Long[0] : mcp.serverIds.toArray(new Long[0]);
                config.skillConfig.mcpPlugins.add(item);
            }
        }
        req.agentConfig = config;
        return req;
    }
}
