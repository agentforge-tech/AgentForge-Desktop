package cloud.changlu.agentforge.desktop.modules.account.agent;

import cloud.changlu.agentforge.desktop.modules.account.service.IAccountService;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.AgentConfig;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformAgentBinding;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformMcpBinding;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformPluginBinding;

import com.dtstack.ai.chat.sdk.domain.vo.DesktopAgentConfigVo;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 桌面 Agent 平台资源绑定同步。
 *
 * <p>平台只提供资源 ID，本地只覆盖 platformAgentBinding，不修改模型、提示词、记忆和本地 Skill。
 */
@Service
public class DesktopAgentSyncService {
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final IAccountService accountService;
    private final DesktopConfigStore configStore;

    public DesktopAgentSyncService(IAccountService accountService, DesktopConfigStore configStore) {
        this.accountService = accountService;
        this.configStore = configStore;
    }

    /**
     * 从平台拉取当前账号的桌面 Agent 配置，并替换本地 platformAgentBinding。
     *
     * <p>只覆盖资源绑定字段，不修改本地模型、系统提示词、记忆和本地 Skill。
     */
    public synchronized PlatformAgentBinding sync() {
        DesktopAgentConfigVo remote = accountService.desktopAgentConfig();
        if (remote == null || remote.aid == null || remote.aid.trim().isEmpty()) {
            throw new IllegalArgumentException("平台未返回桌面 Agent 配置");
        }

        AgentConfig agent = findBoundAgent(remote.aid);
        if (agent == null) {
            agent = configStore.defaultAgent();
        }
        if (agent == null) {
            throw new IllegalArgumentException("本地工作台 Agent 尚未初始化，请先完成 Agent 初始化");
        }

        PlatformAgentBinding binding = project(remote);
        agent.platformAgentBinding = binding;
        configStore.upsertAgent(agent);
        return binding;
    }

    /** 返回当前本地 Agent 绑定的平台资源配置，未绑定时返回 null。 */
    public PlatformAgentBinding status() {
        AgentConfig agent = findBoundAgent(null);
        if (agent == null) {
            agent = configStore.defaultAgent();
        }
        return agent == null ? null : agent.platformAgentBinding;
    }

    /** 优先按平台 configAid 查找已绑定 Agent；configAid 为空时返回第一个已绑定 Agent。 */
    private AgentConfig findBoundAgent(String configAid) {
        for (AgentConfig agent : configStore.listAgents()) {
            PlatformAgentBinding binding = agent.platformAgentBinding;
            if (binding == null || binding.configAid == null) {
                continue;
            }
            if (configAid == null || configAid.equals(binding.configAid)) {
                return agent;
            }
        }
        return null;
    }

    /** 将平台 DTO 投影为本地可序列化的资源配置快照。 */
    private PlatformAgentBinding project(DesktopAgentConfigVo remote) {
        PlatformAgentBinding binding = new PlatformAgentBinding();
        binding.configAid = remote.aid;
        binding.configVersion = remote.configVersion;
        binding.syncedAt = LocalDateTime.now().format(TIME_FORMATTER);

        DesktopAgentConfigVo.ResourceConfig resource = remote.agentConfig;
        if (resource == null) {
            return binding;
        }
        binding.knowledgeIds =
                resource.knowledgeIds == null
                        ? new ArrayList<Long>()
                        : new ArrayList<Long>(resource.knowledgeIds);

        if (resource.skillConfig != null && resource.skillConfig.plugins != null) {
            for (DesktopAgentConfigVo.PluginBinding plugin : resource.skillConfig.plugins) {
                if (plugin == null || plugin.pluginId == null) {
                    continue;
                }
                PlatformPluginBinding item = new PlatformPluginBinding();
                item.pluginId = plugin.pluginId;
                item.pluginMethodIds = toList(plugin.pluginMethodIds);
                binding.plugins.add(item);
            }
        }

        if (resource.skillConfig != null && resource.skillConfig.mcpPlugins != null) {
            for (DesktopAgentConfigVo.McpBinding mcp : resource.skillConfig.mcpPlugins) {
                if (mcp == null || mcp.pluginId == null) {
                    continue;
                }
                PlatformMcpBinding item = new PlatformMcpBinding();
                item.pluginId = mcp.pluginId;
                item.serverIds = toList(mcp.serverIds);
                binding.mcpPlugins.add(item);
            }
        }

        if (resource.relAgentConfig != null && resource.relAgentConfig.relAgentAids != null) {
            binding.relAgentAids = new ArrayList<String>(resource.relAgentConfig.relAgentAids);
        }
        return binding;
    }

    /** 数组转 List，统一本地绑定结构并避免 null。 */
    private static List<Long> toList(Long[] values) {
        if (values == null || values.length == 0) {
            return new ArrayList<Long>();
        }
        return new ArrayList<Long>(Arrays.asList(values));
    }
}
