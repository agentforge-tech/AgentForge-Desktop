package cloud.changlu.agentforge.desktop.config;

import cloud.changlu.agentforge.desktop.modules.chat.service.MessageEventSnapshotService;
import cloud.changlu.agentforge.agent.extend.middlewares.append.event.UserMessageAppendEventListener;
import cloud.changlu.agentforge.agent.component.governance.interrupt.spi.AgentInterruptStore;
import cloud.changlu.agentforge.agent.extend.middlewares.append.store.UserMessageAppendStore;
import cloud.changlu.agentforge.desktop.modules.chat.append.SqliteUserMessageAppendStore;
import cloud.changlu.agentforge.desktop.modules.chat.context.DesktopAgentContextAccessor;
import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentInterruptSnapshotMapper;
import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentMemoryMapper;
import cloud.changlu.agentforge.desktop.modules.chat.dao.UserMessageAppendMapper;
import cloud.changlu.agentforge.desktop.modules.chat.interrupt.AgentInterruptSnapshotCodec;
import cloud.changlu.agentforge.desktop.modules.chat.interrupt.DesktopInterruptEventContentFactory;
import cloud.changlu.agentforge.desktop.modules.chat.interrupt.SqliteAgentInterruptStore;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.DesktopUserMessageAppendEventListener;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.ServiceStreamingMiddleware;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.SessionLifecycleMiddleware;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMapper;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMessageMapper;
import cloud.changlu.agentforge.desktop.store.SqliteChatMemoryStore;
import cloud.changlu.agentforge.service.schedule.tool.approval.ToolApprovalContentEnricher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DesktopAgentConfiguration {

    @Bean
    public DesktopAgentContextAccessor desktopAgentContextAccessor() {
        return new DesktopAgentContextAccessor();
    }

    @Bean
    public DesktopInterruptEventContentFactory desktopInterruptEventContentFactory(
            DesktopAgentContextAccessor contextAccessor,
            ToolApprovalContentEnricher toolApprovalContentEnricher) {
        return new DesktopInterruptEventContentFactory(
                contextAccessor, toolApprovalContentEnricher);
    }

    @Bean
    public SessionLifecycleMiddleware sessionLifecycleMiddleware(
            AgentSessionMapper agentSessionMapper,
            AgentSessionMessageMapper agentSessionMessageMapper,
            MessageEventSnapshotService snapshots,
            ObjectMapper objectMapper) {
        return new SessionLifecycleMiddleware(
                agentSessionMapper, agentSessionMessageMapper, snapshots, objectMapper);
    }

    @Bean
    public ServiceStreamingMiddleware serviceStreamingMiddleware(
            SessionLifecycleMiddleware sessionLifecycleMiddleware,
            DesktopInterruptEventContentFactory interruptContentFactory) {
        return new ServiceStreamingMiddleware(
                sessionLifecycleMiddleware, interruptContentFactory);
    }

    @Bean
    public AgentInterruptStore agentInterruptStore(
            AgentInterruptSnapshotMapper mapper,
            ObjectMapper objectMapper,
            DesktopAgentContextAccessor contextAccessor,
            SessionLifecycleMiddleware lifecycle,
            ServiceStreamingMiddleware streaming) {
        return new SqliteAgentInterruptStore(
                mapper, new AgentInterruptSnapshotCodec(objectMapper), contextAccessor,
                (context, failure) -> {
                    if (!lifecycle.ownsExecution(context)) return;
                    try {
                        streaming.onError(context.getMemoryId(), failure);
                    } finally {
                        lifecycle.finishWithError(context.getMemoryId(), failure);
                    }
                });
    }

    @Bean
    public UserMessageAppendStore userMessageAppendStore(UserMessageAppendMapper mapper) {
        return new SqliteUserMessageAppendStore(mapper);
    }

    @Bean
    public UserMessageAppendEventListener userMessageAppendEventListener(
            ServiceStreamingMiddleware streamingMiddleware,
            SessionLifecycleMiddleware lifecycleMiddleware) {
        return new DesktopUserMessageAppendEventListener(
                streamingMiddleware, lifecycleMiddleware);
    }

    @Bean
    public SqliteChatMemoryStore sqliteChatMemoryStore(AgentMemoryMapper memoryMapper) {
        return new SqliteChatMemoryStore(memoryMapper);
    }
}
