package cloud.changlu.agentforge.desktop.modules.agent.attachment;

import cloud.changlu.agentforge.desktop.modules.model.domain.ModelParam;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DesktopModelCapabilitiesTest {

    private final DesktopModelCapabilities capabilities = new DesktopModelCapabilities();

    @Test
    void explicitCapacityWinsOverRegistry() {
        DesktopConfigStore.ModelConfig model = model("gpt-4o-mini", "https://api.openai.com/v1");
        model.modelParam = param(32, 4);

        assertEquals(32000, capabilities.maxInputTokens(model));
        assertEquals(4000, capabilities.maxOutputTokens(model));
    }

    @Test
    void unsetCapacityFallsBackToRegistry() {
        DesktopConfigStore.ModelConfig model = model("deepseek-chat", "https://api.deepseek.com");

        int expectedInput = capabilities.inputKTokens(model) * 1000;
        assertEquals(expectedInput, capabilities.maxInputTokens(model));
        assertTrue(expectedInput > 0);
        assertTrue(capabilities.maxOutputTokens(model) > 0);
    }

    @Test
    void nonPositiveCapacityIsTreatedAsUnset() {
        DesktopConfigStore.ModelConfig model = model("gpt-4o-mini", "https://api.openai.com/v1");
        model.modelParam = param(0, -1);

        assertEquals(capabilities.inputKTokens(model) * 1000, capabilities.maxInputTokens(model));
        assertEquals(capabilities.outputKTokens(model) * 1000, capabilities.maxOutputTokens(model));
    }

    @Test
    void toActualTokensConvertsAndFallsBack() {
        assertEquals(128000, DesktopModelCapabilities.toActualTokens(null, 128));
        assertEquals(2000, DesktopModelCapabilities.toActualTokens(2, 128));
        assertEquals(128000, DesktopModelCapabilities.toActualTokens(0, 128));
    }

    private static ModelParam param(Integer maxInputKTokens, Integer maxOutputKTokens) {
        ModelParam param = new ModelParam();
        param.setMaxInputKTokens(maxInputKTokens);
        param.setMaxOutputKTokens(maxOutputKTokens);
        return param;
    }

    private static DesktopConfigStore.ModelConfig model(String modelName, String url) {
        DesktopConfigStore.ModelConfig model = new DesktopConfigStore.ModelConfig();
        model.modelName = modelName;
        model.url = url;
        return model;
    }
}
