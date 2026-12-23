package cloud.changlu.agentforge.desktop.modules.model.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 模型参数（可选覆盖项）。
 *
 * <p>把「可调的模型参数」收拢到一个对象里，避免在模型实体上不断追加散落字段：
 *
 * <ul>
 *   <li>所有字段均可空，<b>为空表示跟随 {@code LlmModelConfigRegistry} 的模型规格</b>；
 *   <li>容量类字段统一以 K（千 token）为单位，运行期再由 {@code DesktopModelCapabilities} 换算成实际 token。
 * </ul>
 *
 * <p>后续新增可调参数（如温度、topP、是否支持工具等）直接在本类追加字段即可，模型实体与接口结构无需变更。
 *
 * @author changlu
 * @since 2026-12-23
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ModelParam {

    /** 最大输入上下文，单位 K；为空表示按模型注册表推断。 */
    private Integer maxInputKTokens;

    /** 最大输出 token，单位 K；为空表示按模型注册表推断。 */
    private Integer maxOutputKTokens;

    public Integer getMaxInputKTokens() {
        return maxInputKTokens;
    }

    public void setMaxInputKTokens(Integer maxInputKTokens) {
        this.maxInputKTokens = maxInputKTokens;
    }

    public Integer getMaxOutputKTokens() {
        return maxOutputKTokens;
    }

    public void setMaxOutputKTokens(Integer maxOutputKTokens) {
        this.maxOutputKTokens = maxOutputKTokens;
    }

    /** 无任何有效配置时视为空对象，便于持久化时省略。不参与 JSON 序列化。 */
    @JsonIgnore
    public boolean isEmpty() {
        return maxInputKTokens == null && maxOutputKTokens == null;
    }

    /** 把非正数规整为 null（即「未配置」），避免脏数据写进配置文件。 */
    public void normalize() {
        if (maxInputKTokens != null && maxInputKTokens <= 0) {
            maxInputKTokens = null;
        }
        if (maxOutputKTokens != null && maxOutputKTokens <= 0) {
            maxOutputKTokens = null;
        }
    }
}
