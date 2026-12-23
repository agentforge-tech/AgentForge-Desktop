package cloud.changlu.agentforge.desktop.modules.model;

import cloud.changlu.agentforge.model.registry.constant.ChatModelProperties;
import cloud.changlu.agentforge.model.registry.constant.LlmConstant;
import cloud.changlu.agentforge.model.registry.enums.LlmEnum;

import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 验证「仅 Xinference 关闭思考」这一路由契约。
 *
 * <p>背景：本地直连 Xinference 时该引擎会把回答写进 {@code reasoning_content}，
 * 必须在请求侧关闭思考；而其他 provider（含协议固定为 OpenAI 的平台模型）不应被写入该参数，
 * 否则会把厂商私有语义透传给不支持的实现。
 *
 * @author changlu
 * @since 2026-12-23
 */
public class XinferenceProviderRoutingTest {

    @Test
    public void shouldExposeXinferenceProviderCode() {
        assertEquals(5, LlmEnum.XINFERENCE.getCode());
        // 平台模型固定走 OpenAI 协议，不应等于 Xinference 的 code
        assertNotEquals(LlmEnum.OPENAI.getCode(), LlmEnum.XINFERENCE.getCode());
    }

    /** 仅 Xinference 分支写入 disableThinking。 */
    @Test
    public void shouldOnlyWriteDisableThinkingForXinference() {
        Properties xinference =
                ChatModelProperties.builder()
                        .timeout(600)
                        .returnThinking(true)
                        .disableThinking(Boolean.TRUE)
                        .build()
                        .toProperties();
        assertEquals("true", xinference.getProperty(LlmConstant.DISABLE_THINKING));

        // 非 Xinference 传 null，属性不应出现
        Properties others =
                ChatModelProperties.builder()
                        .timeout(600)
                        .returnThinking(true)
                        .disableThinking(null)
                        .build()
                        .toProperties();
        assertNull(others.getProperty(LlmConstant.DISABLE_THINKING));
        assertFalse(others.containsKey(LlmConstant.DISABLE_THINKING));
    }

    /** 思考内容回传开关与「是否关闭思考」是两件事，不能互相影响。 */
    @Test
    public void shouldKeepReturnThinkingIndependent() {
        Properties props =
                ChatModelProperties.builder()
                        .returnThinking(true)
                        .disableThinking(null)
                        .build()
                        .toProperties();

        assertEquals("true", props.getProperty(LlmConstant.RETURN_THINKING));
        assertNull(props.getProperty(LlmConstant.DISABLE_THINKING));
    }
}
