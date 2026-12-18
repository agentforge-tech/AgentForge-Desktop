package cloud.changlu.agentforge.desktop.modules.account.controller;

import cloud.changlu.agentforge.desktop.modules.account.agent.DesktopAgentSyncService;
import cloud.changlu.agentforge.desktop.modules.account.service.IAccountService;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformAgentBinding;

import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.AgentQueryReq;
import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ConfigUpdateReq;
import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ResourceQueryReq;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.KnowledgeOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.McpPluginOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.PluginMethodOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.PluginOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.RelAgentOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.SelectionPage;
import com.dtstack.knowledge.business.domain.agent.dto.AgentPublicPageQueryDTO;
import com.dtstack.knowledge.business.domain.agent.vo.AgentPublicPageVo;
import com.dtstack.knowledge.common.domain.common.pager.PageResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 本地工作台平台资源绑定接口。 */
@RestController
@RequestMapping("/api/desktop-agent")
public class DesktopAgentController {
    private final DesktopAgentSyncService syncService;
    private final IAccountService accountService;

    public DesktopAgentController(
            DesktopAgentSyncService syncService, IAccountService accountService) {
        this.syncService = syncService;
        this.accountService = accountService;
    }

    /** 查询本地 Agent 当前持有的平台资源绑定快照。 */
    @GetMapping("/status")
    public PlatformAgentBinding status() {
        return syncService.status();
    }

    /**
     * 登录后或手动刷新时，从平台拉取最新资源绑定并落盘。
     *
     * <p>平台接口不可用或平台未提供该能力时，前端按空状态展示，不阻塞工作台主流程。
     */
    @PostMapping("/sync")
    public PlatformAgentBinding sync() {
        return syncService.sync();
    }

    @GetMapping("/resources/knowledge")
    public PageResult<List<Map<String, Object>>> knowledge(
            @RequestParam(defaultValue = "1") int currentPage,
            @RequestParam(defaultValue = "12") int pageSize,
            @RequestParam(required = false) String name) {
        return accountService.desktopKnowledgePage(page(currentPage, pageSize, name));
    }

    @GetMapping("/resources/plugins")
    public PageResult<List<Map<String, Object>>> plugins(
            @RequestParam(defaultValue = "1") int currentPage,
            @RequestParam(defaultValue = "12") int pageSize,
            @RequestParam(required = false) String name) {
        return accountService.desktopPluginPage(page(currentPage, pageSize, name));
    }

    @GetMapping("/resources/mcp")
    public PageResult<List<Map<String, Object>>> mcp(
            @RequestParam(defaultValue = "1") int currentPage,
            @RequestParam(defaultValue = "12") int pageSize,
            @RequestParam(required = false) String name) {
        return accountService.desktopMcpPage(page(currentPage, pageSize, name));
    }

    @GetMapping("/resources/agents")
    public PageResult<List<AgentPublicPageVo>> agents(
            @RequestParam(defaultValue = "1") int currentPage,
            @RequestParam(defaultValue = "12") int pageSize,
            @RequestParam(required = false) String name) {
        AgentPublicPageQueryDTO query = new AgentPublicPageQueryDTO();
        query.setCurrentPage(currentPage);
        query.setPageSize(pageSize);
        query.setAgentName(name);
        return accountService.desktopAgentPage(query);
    }

    @PostMapping("/resources/bind")
    public PlatformAgentBinding bind(@RequestBody ConfigUpdateReq req) {
        accountService.updateDesktopAgentConfig(req);
        return syncService.sync();
    }

    /** 资源选择：知识库列表（含已关联 ID 与筛选）。 */
    @PostMapping("/resources/knowledge/query")
    public SelectionPage<KnowledgeOption> queryKnowledge(
            @RequestBody(required = false) ResourceQueryReq req) {
        return accountService.desktopKnowledgeQuery(req);
    }

    /** 资源选择：HTTP 插件列表。 */
    @PostMapping("/resources/plugins/query")
    public SelectionPage<PluginOption> queryPlugins(
            @RequestBody(required = false) ResourceQueryReq req) {
        return accountService.desktopPluginQuery(req);
    }

    /** 资源选择：插件方法列表。 */
    @GetMapping("/resources/plugins/{pluginId}/methods")
    public List<PluginMethodOption> pluginMethods(@PathVariable("pluginId") Long pluginId) {
        return accountService.desktopPluginMethods(pluginId);
    }

    /** 资源选择：MCP 插件列表。 */
    @PostMapping("/resources/mcp/query")
    public SelectionPage<McpPluginOption> queryMcp(
            @RequestBody(required = false) ResourceQueryReq req) {
        return accountService.desktopMcpQuery(req);
    }

    /** 资源选择：可关联 Agent 列表。 */
    @PostMapping("/resources/agents/query")
    public SelectionPage<RelAgentOption> queryAgents(
            @RequestBody(required = false) AgentQueryReq req) {
        return accountService.desktopAgentQuery(req);
    }

    private static Map<String, Object> page(int currentPage, int pageSize, String name) {
        Map<String, Object> query = new LinkedHashMap<String, Object>();
        query.put("currentPage", currentPage);
        query.put("pageSize", pageSize);
        if (name != null && !name.trim().isEmpty()) query.put("name", name.trim());
        return query;
    }
}
