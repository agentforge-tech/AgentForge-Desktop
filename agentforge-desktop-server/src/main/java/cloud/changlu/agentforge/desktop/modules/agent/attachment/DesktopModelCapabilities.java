package cloud.changlu.agentforge.desktop.modules.agent.attachment;

import cloud.changlu.agentforge.agent.config.LlmModelConfig;
import cloud.changlu.agentforge.agent.config.LlmModelConfigRegistry;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelParam;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore;
import cloud.changlu.agentforge.model.registry.enums.LlmEnum;

import org.springframework.stereotype.Component;

/**
 * 把桌面模型配置映射为运行时需要的模型能力（模态 + 容量）。
 *
 * <p>统一遵循「显式声明优先，未声明回退框架注册表」：
 *
 * <ul>
 *   <li>{@code supportsImage}：视觉能力，未声明时回退 {@link LlmModelConfigRegistry}；
 *   <li>{@code modelParam.maxInputKTokens} / {@code modelParam.maxOutputKTokens}：容量按 K
 *       存储，未声明时回退注册表。
 * </ul>
 *
 * <p>新增能力（如 supportsTool）按同一模式扩展即可，运行时与前端都只依赖这里解析后的值。
 *
 * @author changlu
 * @since 2026-11-22
 */
@Component
public class DesktopModelCapabilities {

    /** 注册表查不到时，与框架 {@code LlmModelConfigRegistry.DEFAULT_CONFIG} 保持一致的兜底容量。 */
    private static final int DEFAULT_INPUT_K_TOKENS = 128;

    private static final int DEFAULT_OUTPUT_K_TOKENS = 64;

    public boolean supportsImage(DesktopConfigStore.ModelConfig model) {
        if (model == null) {
            return false;
        }
        if (model.supportsImage != null) {
            return model.supportsImage.booleanValue();
        }
        LlmModelConfig config = registeredConfig(model);
        if (config != null) {
            return config.isSupportsImage();
        }
        // 未注册的自定义模型：Anthropic 协议默认按视觉模型处理，其余保持文本能力。
        return providerCode(model) == LlmEnum.ANTHROPIC.getCode();
    }

    public int providerCode(DesktopConfigStore.ModelConfig model) {
        if (model == null || model.provider == null) {
            return LlmEnum.OPENAI.getCode();
        }
        return model.provider;
    }

    public boolean requiresInlineImage(DesktopConfigStore.ModelConfig model) {
        return providerCode(model) == LlmEnum.ANTHROPIC.getCode();
    }

    /** 有效最大输入上下文（token）。modelParam 显式配置优先，否则回退注册表。 */
    public int maxInputTokens(DesktopConfigStore.ModelConfig model) {
        return toActualTokens(maxInputKTokens(model), inputKTokens(model));
    }

    /** 有效最大输出 token。modelParam 显式配置优先，否则回退注册表。 */
    public int maxOutputTokens(DesktopConfigStore.ModelConfig model) {
        return toActualTokens(maxOutputKTokens(model), outputKTokens(model));
    }

    /** 用户显式配置的最大上下文（K）；未配置返回 null。 */
    public Integer maxInputKTokens(DesktopConfigStore.ModelConfig model) {
        ModelParam param = param(model);
        return param == null ? null : param.getMaxInputKTokens();
    }

    /** 用户显式配置的最大输出（K）；未配置返回 null。 */
    public Integer maxOutputKTokens(DesktopConfigStore.ModelConfig model) {
        ModelParam param = param(model);
        return param == null ? null : param.getMaxOutputKTokens();
    }

    /** 有效最大输入上下文（K），用于配置回填与前端展示。 */
    public int inputKTokens(DesktopConfigStore.ModelConfig model) {
        LlmModelConfig config = registeredConfig(model);
        return config == null ? DEFAULT_INPUT_K_TOKENS : config.getMaxInputKTokens();
    }

    /** 有效最大输出（K）。 */
    public int outputKTokens(DesktopConfigStore.ModelConfig model) {
        LlmModelConfig config = registeredConfig(model);
        return config == null ? DEFAULT_OUTPUT_K_TOKENS : config.getMaxOutputKTokens();
    }

    /**
     * K -> 实际 token 数，并按 int 上限截断（对齐服务端 {@code toActualTokens} 语义）。
     *
     * @param kTokens 用户显式配置的 K 值，为空或非正数表示未配置
     * @param fallbackKTokens 回退的 K 值
     */
    static int toActualTokens(Integer kTokens, int fallbackKTokens) {
        int effectiveK = kTokens == null || kTokens <= 0 ? fallbackKTokens : kTokens;
        long actual = (long) effectiveK * 1000L;
        return actual > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) actual;
    }

    private static ModelParam param(DesktopConfigStore.ModelConfig model) {
        return model == null ? null : model.modelParam;
    }

    private LlmModelConfig registeredConfig(DesktopConfigStore.ModelConfig model) {
        if (model == null) {
            return null;
        }
        boolean registered =
                LlmModelConfigRegistry.hasExactConfig(model.url, model.modelName)
                        || LlmModelConfigRegistry.hasModelNameConfig(model.modelName);
        return registered ? LlmModelConfigRegistry.getConfig(model.url, model.modelName) : null;
    }
}
