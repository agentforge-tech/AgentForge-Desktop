package cloud.changlu.agentforge.desktop.modules.account.agent.tools.plugin;

import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformResourcePromptProvider;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformToolContext;
import cloud.changlu.agentforge.model.chat.message.ToolExecutionRequest;
import cloud.changlu.agentforge.model.tool.ToolExecutor;
import cloud.changlu.agentforge.model.tool.spec.ToolSpecification;

import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.PluginInvokeReq;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.PluginInvokeResult;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.ToolDescriptor;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopPluginClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Collections;
import java.util.Map;

/** HTTP 插件方法 Tool，每个平台插件方法一个实例。 */
public final class PlatformPluginMethodTool
        implements ToolExecutor, PlatformResourcePromptProvider {
    private final IDesktopPluginClient client;
    private final PlatformToolContext context;
    private final ObjectMapper objectMapper;
    private final ToolDescriptor descriptor;
    private final ToolSpecification specification;

    /** 工具名、描述和 Schema 均由平台插件方法描述生成。 */
    public PlatformPluginMethodTool(
            IDesktopPluginClient client,
            PlatformToolContext context,
            ObjectMapper objectMapper,
            ToolDescriptor descriptor,
            ToolSpecification specification) {
        this.client = client;
        this.context = context;
        this.objectMapper = objectMapper;
        this.descriptor = descriptor;
        this.specification = specification;
    }

    public ToolSpecification specification() {
        return specification;
    }

    /** 插件方法提示词由平台下发的工具描述承载，无需额外系统提示词。 */
    @Override
    public String platformSystemPrompt() {
        return "";
    }

    /** 参数由模型生成，执行时直接代理到平台插件方法。 */
    @Override
    public String execute(ToolExecutionRequest request, Object memoryId) {
        PluginInvokeReq req = new PluginInvokeReq();
        req.pluginId = descriptor.resourceId;
        req.methodId = descriptor.methodId;
        req.arguments = readArguments(request.arguments());
        PluginInvokeResult result = client.invoke(req);
        return result == null ? "" : result.result;
    }

    private Map<String, Object> readArguments(String arguments) {
        if (arguments == null || arguments.trim().isEmpty()) return Collections.emptyMap();
        try {
            return objectMapper.readValue(arguments, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            throw new IllegalArgumentException("插件参数解析失败: " + e.getMessage(), e);
        }
    }
}
