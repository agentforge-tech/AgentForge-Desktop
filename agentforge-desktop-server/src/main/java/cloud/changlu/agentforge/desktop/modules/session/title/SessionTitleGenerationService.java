package cloud.changlu.agentforge.desktop.modules.session.title;

import cloud.changlu.agentforge.agent.proxy.scense.model.AIProxyFactory;
import cloud.changlu.agentforge.desktop.modules.agent.protocal.processor.AgentSessionProcessor;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.ServiceStreamingMiddleware;
import cloud.changlu.agentforge.desktop.modules.model.service.ModelCallDiagnostics;
import cloud.changlu.agentforge.desktop.modules.resource.domain.ResolvedResource;
import cloud.changlu.agentforge.desktop.modules.session.service.AgentSessionService;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore;
import cloud.changlu.agentforge.model.chat.ChatModel;
import cloud.changlu.agentforge.model.registry.LlmFactory;
import cloud.changlu.agentforge.model.registry.config.LlmBasicConfig;
import cloud.changlu.agentforge.model.registry.constant.ChatModelProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 新会话标题的异步生成器。
 *
 * <p>标题任务与主 Agent 解耦：配置缺失、模型调用失败、线程启动失败都只会保留同步兜底标题， 不会影响主对话请求和流式执行。
 */
@Service
public class SessionTitleGenerationService {

    private static final Logger log = LoggerFactory.getLogger(SessionTitleGenerationService.class);

    private final DesktopConfigStore configStore;
    private final AgentSessionService sessionService;
    private final SessionTitleInputExtractor inputExtractor;
    private final ServiceStreamingMiddleware streamingMiddleware;
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();

    public SessionTitleGenerationService(
            DesktopConfigStore configStore,
            AgentSessionService sessionService,
            SessionTitleInputExtractor inputExtractor,
            ServiceStreamingMiddleware streamingMiddleware) {
        this.configStore = configStore;
        this.sessionService = sessionService;
        this.inputExtractor = inputExtractor;
        this.streamingMiddleware = streamingMiddleware;
    }

    public void generateAsync(
            final Long sessionPk,
            final String sessionId,
            final String fallbackTitle,
            final Long modelId,
            final String displayMessage,
            final String rawMessage,
            final List<ResolvedResource> resources) {
        if (sessionPk == null || !inFlight.add(sessionPk)) {
            return;
        }
        Thread titleThread =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    generate(
                                            sessionPk,
                                            sessionId,
                                            fallbackTitle,
                                            modelId,
                                            displayMessage,
                                            rawMessage,
                                            resources);
                                } catch (Throwable error) {
                                    // 标题是增强能力，任何异常都不能污染主对话线程。
                                    log.warn(
                                            "会话标题生成失败, sessionPk={}, errorType={}",
                                            sessionPk,
                                            error.getClass().getSimpleName());
                                } finally {
                                    inFlight.remove(sessionPk);
                                }
                            }
                        },
                        "agentforge-title-" + sessionPk);
        titleThread.setDaemon(true);
        try {
            titleThread.start();
        } catch (RuntimeException error) {
            inFlight.remove(sessionPk);
            log.debug("会话标题线程启动失败, sessionPk={}", sessionPk);
        }
    }

    private void generate(
            Long sessionPk,
            String sessionId,
            String fallbackTitle,
            Long modelId,
            String displayMessage,
            String rawMessage,
            List<ResolvedResource> resources) {
        SessionTitleInput input = inputExtractor.extract(displayMessage, rawMessage, resources);
        if (input.isEmpty()) {
            return;
        }
        configStore.reloadIfChanged();
        DesktopConfigStore.ModelConfig model = configStore.findModel(modelId);
        if (model == null) {
            log.warn("会话标题生成跳过：模型不存在, sessionPk={}, modelId={}", sessionPk, modelId);
            return;
        }

        String renderedInput = input.render();
        long modelCallStartedAt = System.currentTimeMillis();
        log.info(
                "会话标题模型调用开始, sessionPk={}, modelId={}, inputLength={}, userTextLength={}, skillCount={}, resourceCount={}",
                sessionPk,
                modelId,
                renderedInput.length(),
                input.getUserText().length(),
                input.getSkillNames().size(),
                input.getResourceNames().size());

        SessionTitleNamer namer =
                AIProxyFactory.createAiProxy(SessionTitleNamer.class, buildChatModel(model));
        SessionTitleResult result;
        try {
            result = namer.name(renderedInput);
        } catch (RuntimeException error) {
            log.warn(
                    "会话标题模型调用失败, sessionPk={}, modelId={}, elapsedMs={}, errorType={}, modelFailure={}",
                    sessionPk,
                    modelId,
                    System.currentTimeMillis() - modelCallStartedAt,
                    error.getClass().getSimpleName(),
                    ModelCallDiagnostics.describe(error));
            throw error;
        }
        String title = SessionTitleCleaner.clean(result == null ? null : result.getTitle());
        long modelCallElapsedMs = System.currentTimeMillis() - modelCallStartedAt;
        log.info(
                "会话标题模型调用完成, sessionPk={}, modelId={}, elapsedMs={}, responsePresent={}, titleLength={}",
                sessionPk,
                modelId,
                modelCallElapsedMs,
                result != null,
                title.length());
        if (!SessionTitleCleaner.isValid(title)) {
            log.warn(
                    "会话标题结果校验未通过, sessionPk={}, modelId={}, elapsedMs={}, titleLength={}",
                    sessionPk,
                    modelId,
                    modelCallElapsedMs,
                    title.length());
            return;
        }
        if (!sessionService.updateGeneratedTitleIfUnchanged(sessionPk, fallbackTitle, title)) {
            log.info(
                    "会话标题条件更新未生效, sessionPk={}, modelId={}, elapsedMs={}, reason=title_changed_or_session_deleted",
                    sessionPk,
                    modelId,
                    modelCallElapsedMs);
            return;
        }

        log.info(
                "会话标题生成成功并完成落库, sessionPk={}, modelId={}, elapsedMs={}, titleLength={}",
                sessionPk,
                modelId,
                modelCallElapsedMs,
                title.length());

        // 主流仍在线时即时通知；如果主流已结束，前端的轻量轮询会发现数据库中的新标题。
        streamingMiddleware.publish(
                sessionId, AgentSessionProcessor.sessionTitleUpdated(sessionId, title));
    }

    private ChatModel buildChatModel(DesktopConfigStore.ModelConfig model) {
        ChatModelProperties properties =
                ChatModelProperties.builder().timeout(30).returnThinking(false).build();
        LlmBasicConfig llm =
                LlmBasicConfig.builder()
                        .provider(model.provider)
                        .url(model.url)
                        .modelName(model.modelName)
                        .apiKey(configStore.effectiveApiKey(model))
                        .props(properties.toProperties())
                        .build();
        return LlmFactory.buildChatModel(llm);
    }
}
