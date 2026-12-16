package cloud.changlu.agentforge.desktop.modules.trace.middleware;

import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.domain.AgentTraceSnapshot;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DesktopTraceMiddlewareTest {

    @Test
    void copiesAidAndRoundFromContextAndAppliesRoundToSnapshot() {
        Map<String, Object> extensions = new HashMap<String, Object>();
        extensions.put(DesktopTraceMiddleware.EXT_AID, "agt_default");
        extensions.put(DesktopTraceMiddleware.EXT_QUESTION_ROUND, 3);
        AgentChatContext context =
                AgentChatContext.builder().extensions(extensions).build();

        DesktopTraceMiddleware middleware = new DesktopTraceMiddleware(snapshot -> {});
        Map<String, Object> attributes = new LinkedHashMap<String, Object>();
        middleware.enrichAttributes(context, attributes);

        assertEquals("agt_default", attributes.get(DesktopTraceMiddleware.EXT_AID));
        assertEquals(3, attributes.get(DesktopTraceMiddleware.EXT_QUESTION_ROUND));

        AgentTraceSnapshot snapshot = new AgentTraceSnapshot();
        middleware.enrichSnapshot(snapshot, attributes);
        assertEquals(3, snapshot.getQuestionRound());
    }
}
