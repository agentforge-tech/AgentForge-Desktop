package cloud.changlu.agentforge.desktop.modules.model.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ModelParam 的序列化契约与归一行为：保证前端「保存后再打开能回填」。 */
class ModelParamTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void survivesJsonRoundTrip() throws Exception {
        ModelParam param = new ModelParam();
        param.setMaxInputKTokens(326);
        param.setMaxOutputKTokens(16);

        String json = mapper.writeValueAsString(param);
        ModelParam back = mapper.readValue(json, ModelParam.class);

        assertEquals(Integer.valueOf(326), back.getMaxInputKTokens());
        assertEquals(Integer.valueOf(16), back.getMaxOutputKTokens());
    }

    @Test
    void doesNotSerializeHelperMethod() throws Exception {
        ModelParam param = new ModelParam();
        param.setMaxInputKTokens(128);

        String json = mapper.writeValueAsString(param);

        assertTrue(json.contains("maxInputKTokens"));
        // isEmpty 是判断方法，不能因为 getter 命名规则被当成属性写进配置。
        assertFalse(json.contains("empty"), "不应把 isEmpty() 序列化为属性: " + json);
    }

    @Test
    void normalizeDropsNonPositiveValues() {
        ModelParam param = new ModelParam();
        param.setMaxInputKTokens(0);
        param.setMaxOutputKTokens(-1);

        param.normalize();

        assertNull(param.getMaxInputKTokens());
        assertNull(param.getMaxOutputKTokens());
        assertTrue(param.isEmpty());
    }

    @Test
    void unknownFieldsAreIgnored() throws Exception {
        // 前端或旧版本可能多传字段，解析不应失败。
        ModelParam back =
                mapper.readValue("{\"maxInputKTokens\":64,\"futureParam\":1}", ModelParam.class);

        assertEquals(Integer.valueOf(64), back.getMaxInputKTokens());
    }
}
