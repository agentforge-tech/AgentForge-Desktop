package cloud.changlu.agentforge.desktop.modules.account.agent.tools.common;

/**
 * 平台资源 Tool 自描述接口：每个工具自行提供与自身能力对应的系统提示词片段， 由 {@code PlatformResourceToolAssembler}
 * 在装配时统一汇总追加到系统提示词。
 */
public interface PlatformResourcePromptProvider {

    /** 返回该工具对应的系统提示词片段；无需额外提示词时返回空字符串。 */
    String platformSystemPrompt();
}
