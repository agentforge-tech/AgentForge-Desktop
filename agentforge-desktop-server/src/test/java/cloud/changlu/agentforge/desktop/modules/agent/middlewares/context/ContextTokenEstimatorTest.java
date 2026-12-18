package cloud.changlu.agentforge.desktop.modules.agent.middlewares.context;

import cloud.changlu.agentforge.agent.extend.middlewares.compact.TokenStatsUtil;
import cloud.changlu.agentforge.model.chat.message.AiMessage;
import cloud.changlu.agentforge.model.chat.message.ChatMessage;
import cloud.changlu.agentforge.model.chat.message.SystemMessage;
import cloud.changlu.agentforge.model.chat.message.UserMessage;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ContextTokenEstimatorTest {

    @Test
    void appendOnlyAddsTailAndMatchesFullEstimate() {
        ContextTokenEstimator estimator = new ContextTokenEstimator();

        List<ChatMessage> first =
                Arrays.<ChatMessage>asList(
                        SystemMessage.from("you are helpful"), UserMessage.from("hello world"));
        assertEquals(TokenStatsUtil.estimateTotalTokens(first), estimator.estimate("s1", first));

        List<ChatMessage> second = new ArrayList<ChatMessage>(first);
        second.add(AiMessage.from("hi, how can I help?"));
        second.add(UserMessage.from("explain the context usage"));

        assertEquals(TokenStatsUtil.estimateTotalTokens(second), estimator.estimate("s1", second));
    }

    @Test
    void shrinkingOrRewrittenPrefixFallsBackToFullEstimate() {
        ContextTokenEstimator estimator = new ContextTokenEstimator();

        List<ChatMessage> history = new ArrayList<ChatMessage>();
        history.add(SystemMessage.from("system"));
        history.add(UserMessage.from("first question"));
        history.add(AiMessage.from("first answer"));
        estimator.estimate("s2", history);

        // 窗口裁剪：长度变短 -> 全量重算。
        List<ChatMessage> trimmed = Arrays.<ChatMessage>asList(UserMessage.from("first answer"));
        assertEquals(
                TokenStatsUtil.estimateTotalTokens(trimmed), estimator.estimate("s2", trimmed));

        // 前缀被改写但长度不变 -> 尾部锚点不一致 -> 全量重算。
        List<ChatMessage> rewritten = new ArrayList<ChatMessage>();
        rewritten.add(SystemMessage.from("system"));
        rewritten.add(UserMessage.from("different question"));
        rewritten.add(AiMessage.from("different answer"));
        assertEquals(
                TokenStatsUtil.estimateTotalTokens(rewritten), estimator.estimate("s2", rewritten));
    }

    @Test
    void emptyMessagesResetCache() {
        ContextTokenEstimator estimator = new ContextTokenEstimator();
        estimator.estimate("s3", Arrays.<ChatMessage>asList(UserMessage.from("hello")));
        assertEquals(0, estimator.estimate("s3", Collections.<ChatMessage>emptyList()));
    }
}
