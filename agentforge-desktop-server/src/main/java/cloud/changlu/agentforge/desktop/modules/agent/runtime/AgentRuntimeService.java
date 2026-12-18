package cloud.changlu.agentforge.desktop.modules.agent.runtime;

import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.InterruptBatchResumeCommand;
import cloud.changlu.agentforge.agent.component.governance.interrupt.spi.AgentInterruptStore;
import cloud.changlu.agentforge.agent.component.governance.permission.domain.PermissionMode;
import cloud.changlu.agentforge.agent.component.tool.local.LocalToolFactory;
import cloud.changlu.agentforge.agent.config.LlmModelConfigRegistry;
import cloud.changlu.agentforge.agent.config.LlmModelConfigRegistryApi;
import cloud.changlu.agentforge.agent.domain.pojo.AgentSettings;
import cloud.changlu.agentforge.agent.domain.req.AgentRequest;
import cloud.changlu.agentforge.agent.extend.memory.window.MessageWindowChatMemoryProvider;
import cloud.changlu.agentforge.agent.extend.middlewares.LoggingIAgentMiddleware;
import cloud.changlu.agentforge.agent.extend.middlewares.append.UserMessageAppendMiddleware;
import cloud.changlu.agentforge.agent.extend.middlewares.append.event.UserMessageAppendEventListener;
import cloud.changlu.agentforge.agent.extend.middlewares.append.service.IUserMessageAppendService;
import cloud.changlu.agentforge.agent.extend.middlewares.read.middleware.ReadArtifactMiddleware;
import cloud.changlu.agentforge.agent.extend.middlewares.todoplan.listener.TodoPlanListener;
import cloud.changlu.agentforge.agent.extend.middlewares.todoplan.middleware.TodoPlanMiddleware;
import cloud.changlu.agentforge.agent.extend.middlewares.todoplan.tool.TodoPlanTool;
import cloud.changlu.agentforge.agent.stream.TokenStream;
import cloud.changlu.agentforge.desktop.config.DesktopAgentPrompt;
import cloud.changlu.agentforge.desktop.config.DesktopProperties;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.PlatformResourceToolAssembler;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformToolContext;
import cloud.changlu.agentforge.desktop.modules.account.context.AccountTokenContext;
import cloud.changlu.agentforge.desktop.modules.agent.attachment.DesktopModelCapabilities;
import cloud.changlu.agentforge.desktop.modules.agent.middlewares.context.ContextTokenEstimator;
import cloud.changlu.agentforge.desktop.modules.agent.middlewares.context.ContextUsageMiddleware;
import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentExecutionMemoryMapper;
import cloud.changlu.agentforge.desktop.modules.chat.governance.DesktopPermissionModule;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.ExecutionMemorySnapshotMiddleware;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.ServiceStreamingMiddleware;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.SessionLifecycleMiddleware;
import cloud.changlu.agentforge.desktop.modules.preview.middleware.DesktopPreviewArtifactMiddleware;
import cloud.changlu.agentforge.desktop.modules.preview.tool.DesktopPreviewTool;
import cloud.changlu.agentforge.desktop.modules.resource.read.DesktopReadResourceTool;
import cloud.changlu.agentforge.desktop.modules.skill.api.SkillLoader;
import cloud.changlu.agentforge.desktop.modules.skill.tool.DesktopSkillTool;
import cloud.changlu.agentforge.desktop.modules.trace.middleware.DesktopTraceMiddleware;
import cloud.changlu.agentforge.desktop.modules.trace.service.DesktopAgentTraceCollector;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore;
import cloud.changlu.agentforge.desktop.store.SqliteChatMemoryStore;
import cloud.changlu.agentforge.harness.agent.HarnessAgent;
import cloud.changlu.agentforge.harness.runtime.local.LocalRuntime;
import cloud.changlu.agentforge.harness.runtime.local.config.LocalRuntimeOptions;
import cloud.changlu.agentforge.harness.runtime.local.workspace.Workspace;
import cloud.changlu.agentforge.model.chat.ChatModel;
import cloud.changlu.agentforge.model.chat.StreamingChatModel;
import cloud.changlu.agentforge.model.registry.LlmFactory;
import cloud.changlu.agentforge.model.registry.config.LlmBasicConfig;
import cloud.changlu.agentforge.model.registry.constant.ChatModelProperties;
import cloud.changlu.agentforge.model.tool.ToolExecutor;
import cloud.changlu.agentforge.model.tool.spec.ToolSpecification;
import cloud.changlu.agentforge.service.schedule.tool.ScheduleAgentCapabilityFactory;
import cloud.changlu.agentforge.service.schedule.tool.domain.capability.AgentCapabilityContribution;
import cloud.changlu.agentforge.service.schedule.tool.domain.context.ScheduleAgentToolContext;
import cloud.changlu.agentforge.service.schedule.tool.domain.permission.PermissionRule;

import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AgentRuntimeService {

    private final DesktopConfigStore configStore;
    private final DesktopProperties properties;
    private final SqliteChatMemoryStore memoryStore;
    private final ServiceStreamingMiddleware streamingMiddleware;
    private final SessionLifecycleMiddleware sessionLifecycleMiddleware;
    private final IUserMessageAppendService appendService;
    private final UserMessageAppendEventListener appendEventListener;
    private final AgentInterruptStore agentInterruptStore;
    private final AgentExecutionMemoryMapper executionMemoryMapper;
    private final SkillLoader skillLoader;
    private final DesktopModelCapabilities modelCapabilities;
    private final ScheduleAgentCapabilityFactory scheduleAgentCapabilityFactory;
    private final DesktopAgentTraceCollector traceCollector;
    private final PlatformResourceToolAssembler platformResourceToolAssembler;
    private static final LlmModelConfigRegistryApi MODEL_CONFIG_REGISTRY =
            LlmModelConfigRegistry.registry();

    private final Map<String, HarnessAgent> cache = new ConcurrentHashMap<String, HarnessAgent>();
    private volatile long lastRevision = -1L;

    public AgentRuntimeService(
            DesktopConfigStore configStore,
            DesktopProperties properties,
            SqliteChatMemoryStore memoryStore,
            ServiceStreamingMiddleware streamingMiddleware,
            SessionLifecycleMiddleware sessionLifecycleMiddleware,
            IUserMessageAppendService appendService,
            UserMessageAppendEventListener appendEventListener,
            AgentInterruptStore agentInterruptStore,
            AgentExecutionMemoryMapper executionMemoryMapper,
            SkillLoader skillLoader,
            DesktopModelCapabilities modelCapabilities,
            ScheduleAgentCapabilityFactory scheduleAgentCapabilityFactory,
            DesktopAgentTraceCollector traceCollector,
            PlatformResourceToolAssembler platformResourceToolAssembler) {
        this.configStore = configStore;
        this.properties = properties;
        this.memoryStore = memoryStore;
        this.streamingMiddleware = streamingMiddleware;
        this.sessionLifecycleMiddleware = sessionLifecycleMiddleware;
        this.appendService = appendService;
        this.appendEventListener = appendEventListener;
        this.agentInterruptStore = agentInterruptStore;
        this.executionMemoryMapper = executionMemoryMapper;
        this.skillLoader = skillLoader;
        this.modelCapabilities = modelCapabilities;
        this.scheduleAgentCapabilityFactory = scheduleAgentCapabilityFactory;
        this.traceCollector = traceCollector;
        this.platformResourceToolAssembler = platformResourceToolAssembler;
    }

    public HarnessAgent getOrCreate(
            DesktopConfigStore.AgentConfig agent,
            DesktopConfigStore.ModelConfig model,
            String projectPath) {
        return getOrCreate(agent, model, projectPath, PermissionMode.DEFAULT);
    }

    public HarnessAgent getOrCreate(
            DesktopConfigStore.AgentConfig agent,
            DesktopConfigStore.ModelConfig model,
            String projectPath,
            PermissionMode permissionMode) {
        return getOrCreate(agent, model, projectPath, permissionMode, false);
    }

    /** 定时任务等无人值守场景：BYPASS 权限 + 关闭 ask_user，避免运行挂在 WAITING_HITL。 */
    public HarnessAgent getOrCreateHeadless(
            DesktopConfigStore.AgentConfig agent,
            DesktopConfigStore.ModelConfig model,
            String projectPath) {
        return getOrCreate(agent, model, projectPath, PermissionMode.BYPASS, true);
    }

    public HarnessAgent getOrCreate(
            DesktopConfigStore.AgentConfig agent,
            DesktopConfigStore.ModelConfig model,
            String projectPath,
            PermissionMode permissionMode,
            boolean headless) {
        refreshIfNeeded();
        Workspace workspace = resolveWorkspace(agent.aid, projectPath);
        PermissionMode mode = permissionMode == null ? PermissionMode.DEFAULT : permissionMode;
        String key = key(agent.aid, model.id, mode, workspace.root(), headless, agent);
        HarnessAgent existing = cache.get(key);
        if (existing != null) {
            return existing;
        }
        synchronized (key.intern()) {
            existing = cache.get(key);
            if (existing != null) {
                return existing;
            }
            HarnessAgent created = build(agent, model, workspace, mode, headless);
            cache.put(key, created);
            return created;
        }
    }

    public HarnessAgent warmUp(
            DesktopConfigStore.AgentConfig agent, DesktopConfigStore.ModelConfig model) {
        return getOrCreate(agent, model, null);
    }

    public String builtInSystemPrompt(String aid) {
        return DesktopAgentPrompt.render(null);
    }

    public void stream(HarnessAgent agent, AgentRequest request) {
        agent.runStream(request).ignoreErrors().start();
    }

    /** 后台任务使用的可观察启动入口，允许任务服务在 Agent 收口后清理注册表并生成快照。 */
    public void stream(HarnessAgent agent, AgentRequest request, Runnable finished) {
        TokenStream stream =
                agent.runStream(request)
                        .onCompleteResponse(response -> runQuietly(finished))
                        .onError(error -> runQuietly(finished))
                        .ignoreErrors();
        stream.start();
    }

    public void resumeInterruptStream(HarnessAgent agent, InterruptBatchResumeCommand command) {
        agent.resumeInterruptStream(command).ignoreErrors().start();
    }

    public void resumeInterruptStream(
            HarnessAgent agent, InterruptBatchResumeCommand command, Runnable finished) {
        TokenStream stream =
                agent.resumeInterruptStream(command)
                        .onCompleteResponse(response -> runQuietly(finished))
                        .onError(error -> runQuietly(finished))
                        .ignoreErrors();
        stream.start();
    }

    public String createExecutionId(HarnessAgent agent) {
        return agent.createExecutionId();
    }

    public void cancel(HarnessAgent agent, String sessionId, String executionId) {
        agent.cancel(sessionId, executionId);
    }

    public void evict(String aid) {
        if (aid == null) {
            return;
        }
        String prefix = aid + "::";
        cache.entrySet()
                .removeIf(
                        entry -> {
                            if (!entry.getKey().startsWith(prefix)) {
                                return false;
                            }
                            close(entry.getValue());
                            return true;
                        });
    }

    public void evict(String aid, Long modelId) {
        if (aid == null || modelId == null) {
            return;
        }
        String prefix = aid + "::" + modelId + "::";
        cache.entrySet()
                .removeIf(
                        entry -> {
                            if (!entry.getKey().startsWith(prefix)) {
                                return false;
                            }
                            close(entry.getValue());
                            return true;
                        });
    }

    public void clearAll() {
        for (HarnessAgent agent : cache.values()) {
            close(agent);
        }
        cache.clear();
    }

    @PreDestroy
    public void shutdown() {
        clearAll();
    }

    public void refreshIfNeeded() {
        configStore.reloadIfChanged();
        long revision = configStore.revision();
        if (revision != lastRevision) {
            clearAll();
            lastRevision = revision;
        }
    }

    /**
     * 定时任务能力装配：在构建 Agent 前统一完成 systemPrompt 追加、tools 绑定与 permissionRules 收集。
     *
     * <p>能力模块（如定时任务）只需返回 {@code AgentCapability}/{@code CapabilityToolAssembly}，由 {@link
     * AgentCapabilityContribution} 汇总三类产物；默认全部安装，后续新增能力时在本方法内追加一行即可， 主装配流程无需感知具体能力的工具、提示词或权限细节。
     */
    private void bindScheduleCapability(
            String aid,
            StringBuilder systemPrompt,
            List<Object> toolBeans,
            List<PermissionRule> permissionRules) {
        ScheduleAgentToolContext scheduleContext =
                ScheduleAgentToolContext.builder()
                        .aid(aid)
                        .userId(1L)
                        .timezone("Asia/Shanghai")
                        .build();
        AgentCapabilityContribution contribution =
                AgentCapabilityContribution.collect(
                        scheduleAgentCapabilityFactory.buildToolAssembly(scheduleContext));
        toolBeans.addAll(contribution.getTools());
        permissionRules.addAll(contribution.getPermissionRules());
        if (!contribution.getSystemPrompt().isEmpty()) {
            systemPrompt.append(contribution.getSystemPrompt());
        }
    }

    private HarnessAgent build(
            DesktopConfigStore.AgentConfig agent,
            DesktopConfigStore.ModelConfig model,
            Workspace workspace,
            PermissionMode permissionMode,
            boolean headless) {
        //        LlmModelConfig modelAdvancedConfig =
        //                MODEL_CONFIG_REGISTRY.getConfig(llmConfig.getUrl(),
        // llmConfig.getModelName());
        // 模型读超时改为可配置（默认 600s），避免 provider/网络卡死时按 2 小时挂起。
        int modelTimeoutSeconds = this.properties.getModel().getTimeoutSeconds();
        if (modelTimeoutSeconds <= 0) {
            modelTimeoutSeconds = 600;
        }
        ChatModelProperties modelProperties =
                ChatModelProperties.builder()
                        .timeout(modelTimeoutSeconds)
                        .returnThinking(true)
                        .build();
        LlmBasicConfig llm =
                LlmBasicConfig.builder()
                        .provider(model.provider)
                        .url(model.url)
                        .modelName(model.modelName)
                        .apiKey(configStore.effectiveApiKey(model))
                        .props(modelProperties.toProperties())
                        .build();

        int maxMessages = resolveMaxMessages(agent);
        MessageWindowChatMemoryProvider memoryProvider =
                new MessageWindowChatMemoryProvider(maxMessages, memoryStore);

        ChatModel chatModel = LlmFactory.buildChatModel(llm);
        StreamingChatModel streamingChatModel = LlmFactory.buildStreamChatModel(llm);
        LocalRuntime runtime =
                LocalRuntime.builder()
                        .options(
                                LocalRuntimeOptions.builder()
                                        // 5分钟超时，避免长时间阻塞 Agent 执行。
                                        .commandTimeoutMillis(5 * 60 * 1000)
                                        // 使用桌面端注入的 shell（自带能力工具 PATH）：
                                        // 否则后端由外部进程（IDEA 等）启动时，Agent 里会找不到 rg 等工具。
                                        .shell(resolveShell())
                                        .build())
                        .workspace(workspace)
                        .build();
        StringBuilder systemPrompt =
                new StringBuilder(
                        DesktopPreviewTool.appendSystemPrompt(
                                TodoPlanTool.appendSystemPrompt(
                                        DesktopAgentPrompt.render(
                                                null,
                                                skillLoader.loadSkillIndex(workspace.root())))));

        ReadArtifactMiddleware readArtifactMiddleware =
                ReadArtifactMiddleware.builder()
                        .supportsImage(modelCapabilities.supportsImage(model))
                        .requiresInlineImage(modelCapabilities.requiresInlineImage(model))
                        .build();

        // 桌面附加工具：技能、资源阅读、任务计划、资源产物预览。
        List<Object> localToolBeans = new ArrayList<Object>();
        localToolBeans.add(new DesktopSkillTool(skillLoader, workspace.root()));
        localToolBeans.add(new DesktopReadResourceTool());
        localToolBeans.add(new TodoPlanTool());
        localToolBeans.add(new DesktopPreviewTool());

        // 构建 Agent 之前，统一装配定时任务能力：systemPrompt / tools / permissionRules。
        List<PermissionRule> capabilityRules = new ArrayList<PermissionRule>();
        bindScheduleCapability(agent.aid, systemPrompt, localToolBeans, capabilityRules);

        Map<ToolSpecification, ToolExecutor> toolSpecificationToolExecutorMap =
                LocalToolFactory.buildLocalToolsWithThought(localToolBeans, true);
        appendPlatformResourceTools(agent, toolSpecificationToolExecutorMap, systemPrompt);

        try {
            return HarnessAgent.builder()
                    .runtime(runtime)
                    .additionalTools(toolSpecificationToolExecutorMap)
                    .agentName(agent.name)
                    .systemPrompt(systemPrompt.toString())
                    .chatModel(chatModel)
                    .streamingChatModel(streamingChatModel)
                    .chatMemoryProvider(memoryProvider)
                    .permissionInterruptModule(
                            DesktopPermissionModule.build(
                                    agentInterruptStore,
                                    headless ? PermissionMode.BYPASS : permissionMode,
                                    capabilityRules))
                    .agentSettings(AgentSettings.builder().maxSteps(10000).aiCallRetry(3).build())
                    .middleware(new UserMessageAppendMiddleware(appendService, appendEventListener))
                    .middleware(readArtifactMiddleware)
                    .middleware(new TodoPlanMiddleware(TodoPlanListener.noop()))
                    .middleware(
                            new DesktopPreviewArtifactMiddleware(
                                    streamingMiddleware, sessionLifecycleMiddleware))
                    .middleware(new LoggingIAgentMiddleware())
                    .middleware(streamingMiddleware)
                    .middleware(sessionLifecycleMiddleware)
                    // 每轮 LLM 完成推送上下文用量；放在会话/流式中间件之后，复用其 SSE 与事件持久化。
                    .middleware(
                            new ContextUsageMiddleware(
                                    streamingMiddleware,
                                    sessionLifecycleMiddleware,
                                    new ContextTokenEstimator()))
                    // 执行记忆快照必须最后装配：其它中间件收口完成后再读最终记忆，避免拿到中间态。
                    .middleware(new ExecutionMemorySnapshotMiddleware(executionMemoryMapper))
                    // 链路追踪只观察不改写，放在最后记录前序中间件处理后的最终结果。
                    .middleware(new DesktopTraceMiddleware(traceCollector))
                    .build();
        } catch (RuntimeException e) {
            runtime.close();
            throw e;
        } catch (Error e) {
            runtime.close();
            throw e;
        }
    }

    /**
     * 解析 Agent 工具命令要用的 shell。
     *
     * <p>桌面端会注入一个"自带能力工具 PATH"的包装脚本（~/.agenthub-desktop/tools/bin/agentforge-sh）， 它保证 rg 等工具在 Agent
     * 的 shell 里一定可被解析到。 这里做存在性与可执行校验，异常时回退 /bin/sh，避免因为配置问题让整个执行链路不可用。
     */
    private String resolveShell() {
        String shell = properties.getShell();
        if (shell == null || shell.trim().isEmpty()) {
            return "/bin/sh";
        }
        Path path = Paths.get(shell.trim());
        if (!Files.isRegularFile(path) || !Files.isExecutable(path)) {
            return "/bin/sh";
        }
        return path.toString();
    }

    private Workspace resolveWorkspace(String aid, String projectPath) {
        Path root =
                projectPath == null || projectPath.trim().isEmpty()
                        ? properties.rootPath().resolve("workspace")
                        : java.nio.file.Paths.get(projectPath.trim());
        try {
            if (projectPath == null || projectPath.trim().isEmpty()) {
                Files.createDirectories(root);
            }
        } catch (IOException e) {
            throw new IllegalStateException("failed to create agent workspace: " + root, e);
        }
        return Workspace.builder().id(aid).root(root).build();
    }

    private static void close(HarnessAgent agent) {
        if (agent != null) {
            agent.close();
        }
    }

    private static void runQuietly(Runnable runnable) {
        if (runnable == null) {
            return;
        }
        try {
            runnable.run();
        } catch (RuntimeException ignored) {
            // 清理动作不能反向影响 Agent 生命周期。
        }
    }

    private static int resolveMaxMessages(DesktopConfigStore.AgentConfig agent) {
        if (agent.agentConfig == null
                || agent.agentConfig.chatMemoryConfig == null
                || agent.agentConfig.chatMemoryConfig.memoryConfig == null) {
            return 1000;
        }
        Matcher matcher =
                Pattern.compile("\"maxMessage\"\\s*:\\s*(\\d+)")
                        .matcher(agent.agentConfig.chatMemoryConfig.memoryConfig);
        if (matcher.find()) {
            try {
                int value = Integer.parseInt(matcher.group(1));
                return value > 0 ? value : 1000;
            } catch (NumberFormatException ignored) {
                return 1000;
            }
        }
        return 1000;
    }

    /**
     * 合并平台资源 Tool。
     *
     * <p>仅在当前请求携带平台 JWT 且本地 Agent 已绑定平台资源时装配； 平台接口失败时由 Assembler 内部降级，不阻塞本地 Agent 创建。
     */
    private void appendPlatformResourceTools(
            DesktopConfigStore.AgentConfig agent,
            Map<ToolSpecification, ToolExecutor> tools,
            StringBuilder systemPrompt) {
        if (agent == null || agent.platformAgentBinding == null) return;
        String token = AccountTokenContext.current();
        if (token == null || token.trim().isEmpty()) return;

        DesktopConfigStore.PlatformAgentBinding binding = agent.platformAgentBinding;
        String baseUrl = properties.getAccount().getPlatformBaseUrl();
        if (baseUrl == null) return;
        baseUrl = baseUrl.trim().replaceAll("/+$", "");
        if (baseUrl.isEmpty()) return;

        PlatformToolContext context =
                new PlatformToolContext(
                        PlatformToolContext.parseUserId(binding.configAid),
                        token,
                        baseUrl,
                        binding.configAid,
                        binding.configVersion);
        PlatformResourceToolAssembler.PlatformToolAssembly assembly =
                platformResourceToolAssembler.assembleToolAssembly(agent, context);
        tools.putAll(assembly.getTools());
        String platformPrompt = assembly.getSystemPrompt();
        if (!platformPrompt.isEmpty() && systemPrompt != null) {
            systemPrompt.append(platformPrompt);
        }
    }

    private static String key(
            String aid,
            Long modelId,
            PermissionMode permissionMode,
            Path workspaceRoot,
            boolean headless,
            DesktopConfigStore.AgentConfig agent) {
        String tokenSuffix = "";
        if (agent != null && agent.platformAgentBinding != null) {
            String token = AccountTokenContext.current();
            tokenSuffix =
                    token.isEmpty()
                            ? "::platform-no-token"
                            : "::" + Integer.toHexString(token.hashCode());
        }
        return aid
                + "::"
                + modelId
                + "::"
                + permissionMode.name()
                + "::"
                + (headless ? "headless" : "interactive")
                + "::"
                + workspaceRoot
                + tokenSuffix;
    }
}
