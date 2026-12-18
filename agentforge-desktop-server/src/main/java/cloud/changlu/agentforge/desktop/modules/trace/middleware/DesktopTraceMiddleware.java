package cloud.changlu.agentforge.desktop.modules.trace.middleware;

import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.AgentTraceCollector;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.AgentTraceMiddleware;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.domain.AgentTraceSnapshot;

import java.util.Map;

/**
 * 桌面端链路追踪中间件。
 *
 * <p>框架层 {@link AgentTraceMiddleware} 只认识通用 {@code attributes}，不会主动设置业务轮次； 本子类在初始化时把 {@code
 * aid}、{@code questionRound} 从 {@link AgentChatContext} 扩展到通用属性， 并在构造快照时把轮次回填为强类型字段，供 Collector
 * 直接读写。
 */
public class DesktopTraceMiddleware extends AgentTraceMiddleware {

    /** 与 AgentRequest.extensions 中的 key 保持一致。 */
    public static final String EXT_AID = "agentforge.trace.aid";

    public static final String EXT_QUESTION_ROUND = "agentforge.trace.questionRound";

    public DesktopTraceMiddleware(AgentTraceCollector collector) {
        super(collector);
    }

    @Override
    protected void enrichAttributes(AgentChatContext context, Map<String, Object> traceAttributes) {
        copy(context, traceAttributes, EXT_AID);
        copy(context, traceAttributes, EXT_QUESTION_ROUND);
    }

    @Override
    protected void enrichSnapshot(
            AgentTraceSnapshot snapshot, Map<String, Object> traceAttributes) {
        Object round = traceAttributes.get(EXT_QUESTION_ROUND);
        if (round instanceof Number) {
            snapshot.setQuestionRound(((Number) round).intValue());
        }
    }

    private void copy(AgentChatContext context, Map<String, Object> target, String key) {
        Object value = context.getExtension(key);
        if (value != null) {
            target.put(key, value);
        }
    }
}
