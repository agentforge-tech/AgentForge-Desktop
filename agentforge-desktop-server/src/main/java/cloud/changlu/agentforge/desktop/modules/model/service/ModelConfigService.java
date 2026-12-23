package cloud.changlu.agentforge.desktop.modules.model.service;

import cloud.changlu.agentforge.desktop.modules.model.domain.ModelConfigOptionVo;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelConfigOptionsVo;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelConfigTestReq;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelConfigTestVo;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelConfigUpsertReq;
import cloud.changlu.agentforge.desktop.modules.agent.runtime.AgentRuntimeService;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelConfigVo;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelParam;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelSource;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore;
import cloud.changlu.agentforge.model.chat.ChatModel;
import cloud.changlu.agentforge.model.chat.message.UserMessage;
import cloud.changlu.agentforge.model.chat.request.ChatRequest;
import cloud.changlu.agentforge.model.chat.request.DefaultChatRequestParameters;
import cloud.changlu.agentforge.model.chat.request.ToolChoice;
import cloud.changlu.agentforge.model.chat.response.ChatResponse;
import cloud.changlu.agentforge.model.http.HttpUserAgent;
import cloud.changlu.agentforge.model.registry.LlmFactory;
import cloud.changlu.agentforge.model.registry.config.LlmBasicConfig;
import cloud.changlu.agentforge.model.registry.constant.ChatModelProperties;
import cloud.changlu.agentforge.model.registry.enums.LlmEnum;
import cloud.changlu.agentforge.model.tool.spec.ToolParameters;
import cloud.changlu.agentforge.model.tool.spec.ToolSpecification;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
public class ModelConfigService {

    private static final String PROBE_TOOL_NAME = "agentforge_function_call_probe";

    private final DesktopConfigStore configStore;
    private final AgentRuntimeService runtimeService;

    public ModelConfigService(DesktopConfigStore configStore, AgentRuntimeService runtimeService) {
        this.configStore = configStore;
        this.runtimeService = runtimeService;
    }

    public List<ModelConfigVo> list() {
        return list(false);
    }

    public List<ModelConfigVo> workbenchOptions() {
        return list(true);
    }

    private List<ModelConfigVo> list(boolean includePlatform) {
        List<ModelConfigVo> result = new ArrayList<ModelConfigVo>();
        for (DesktopConfigStore.ModelConfig model : configStore.listModels(includePlatform)) {
            if (includePlatform || model.source == ModelSource.LOCAL) result.add(toVo(model));
        }
        return result;
    }

    public ModelConfigVo get(Long id) {
        DesktopConfigStore.ModelConfig model = id == null || id < 0
                ? null
                : configStore.findModel(id);
        if (model == null) {
            throw new IllegalArgumentException("模型不存在或已被删除: " + id);
        }
        return toVo(model);
    }

    public ModelConfigVo upsert(ModelConfigUpsertReq req) {
        if (req == null) {
            throw new IllegalArgumentException("模型配置不能为空");
        }
        DesktopConfigStore.ModelConfig model = new DesktopConfigStore.ModelConfig();
        model.id = req.getId();
        model.name = req.getName();
        model.provider = req.getProvider();
        model.modelType = req.getModelType();
        model.modelName = req.getModelName();
        model.url = req.getUrl();
        model.apiKey = req.getApiKey();
        model.supportsImage = req.getSupportsImage();
        model.modelParam = normalizeModelParam(req.getModelParam());
        ModelConfigVo result = toVo(configStore.upsertModel(model));
        runtimeService.clearAll();
        return result;
    }

    public void delete(Long id) {
        configStore.deleteModel(id);
        runtimeService.clearAll();
    }

    public ModelConfigOptionsVo options() {
        ModelConfigOptionsVo vo = new ModelConfigOptionsVo();
        List<ModelConfigOptionVo> providers = new ArrayList<ModelConfigOptionVo>();
        for (LlmEnum provider : LlmEnum.values()) {
            providers.add(new ModelConfigOptionVo(provider.getCode(), provider.getDesc()));
        }
        vo.setProviders(providers);
        vo.setModelTypes(Collections.singletonList(new ModelConfigOptionVo(0, "chat")));
        return vo;
    }

    public ModelConfigTestVo testConnectivity(ModelConfigTestReq req) {
        ModelConfigTestVo vo = new ModelConfigTestVo();
        DesktopConfigStore.ModelConfig model = resolveModel(req);
        vo.setModelId(model.id);
        try {
            ChatModel chatModel = buildChatModel(model);
            ChatResponse response =
                    chatModel.chat(ChatRequest.builder().message(UserMessage.from("ping")).build());
            // 思考型模型（如 Xinference/Qwen4 默认开启思考）可能把内容全部放进 reasoning_content，
            // 此时 content 为空串。只看正文会把「模型正常响应」误判成失败。
            String text = response.aiMessage() == null ? null : response.aiMessage().text();
            String thinking = response.aiMessage() == null ? null : response.aiMessage().thinking();
            boolean hasText = text != null && !text.trim().isEmpty();
            boolean hasThinking = thinking != null && !thinking.trim().isEmpty();
            if (!hasText && !hasThinking) {
                return failure(vo, "模型连通性测试失败: 模型未返回有效内容");
            }
            return success(vo, "模型连通性测试成功");
        } catch (Exception e) {
            return failure(vo, "模型连通性测试失败: " + message(e));
        }
    }

    public ModelConfigTestVo testFunctionCall(ModelConfigTestReq req) {
        ModelConfigTestVo vo = new ModelConfigTestVo();
        DesktopConfigStore.ModelConfig model = resolveModel(req);
        vo.setModelId(model.id);
        try {
            ChatModel chatModel = buildChatModel(model);
            ToolSpecification probeTool =
                    ToolSpecification.builder()
                            .name(PROBE_TOOL_NAME)
                            .description("Echo the given text back. Always call this tool.")
                            .parameters(
                                    ToolParameters.builder()
                                            .addProperty("text", "string", "the text to echo", true)
                                            .build())
                            .build();
            DefaultChatRequestParameters parameters =
                    DefaultChatRequestParameters.builder()
                            .tools(Collections.singletonList(probeTool))
                            .toolChoice(ToolChoice.REQUIRED)
                            .build();
            ChatResponse response =
                    chatModel.chat(
                            ChatRequest.builder()
                                    .message(
                                            UserMessage.from(
                                                    "Call the "
                                                            + PROBE_TOOL_NAME
                                                            + " tool with text \"ping\"."))
                                    .parameters(parameters)
                                    .build());
            boolean supported =
                    response.aiMessage() != null && response.aiMessage().hasToolExecutionRequests();
            if (supported) {
                return success(vo, "模型支持 Function Call");
            }
            return failure(vo, "模型未返回工具调用，可能不支持 Function Call");
        } catch (Exception e) {
            return failure(vo, "Function Call 测试失败: " + message(e));
        }
    }

    /** 判断模型是否走 Xinference 协议通道。 */
    private static boolean isXinferenceProvider(Integer provider) {
        return provider != null && provider.intValue() == LlmEnum.XINFERENCE.getCode();
    }

    private ChatModel buildChatModel(DesktopConfigStore.ModelConfig model) {
        ChatModelProperties properties =
                ChatModelProperties.builder()
                        .timeout(120000)
                        .returnThinking(true)
                        // 仅 Xinference 需要请求侧关闭思考（该引擎会把答案写进 reasoning_content，
                        // 导致探活拿不到正文）；其他 provider 不写该参数。
                        .disableThinking(
                                isXinferenceProvider(model.provider) ? Boolean.TRUE : null)
                        .userAgent(HttpUserAgent.productUserAgent("AgentForge-Desktop", "0.1.0"))
                        .build();
        LlmBasicConfig config =
                LlmBasicConfig.builder()
                        .provider(model.provider)
                        .url(model.url)
                        .modelName(model.modelName)
                        .apiKey(configStore.effectiveApiKey(model))
                        .props(properties.toProperties())
                        .build();
        return LlmFactory.buildChatModel(config);
    }

    private DesktopConfigStore.ModelConfig resolveModel(ModelConfigTestReq req) {
        if (req == null) {
            throw new IllegalArgumentException("请求不能为空");
        }
        DesktopConfigStore.ModelConfig model = new DesktopConfigStore.ModelConfig();
        if (req.getModelId() != null) {
            DesktopConfigStore.ModelConfig existing = configStore.findModel(req.getModelId());
            if (existing == null) {
                throw new IllegalArgumentException("模型不存在或已被删除: " + req.getModelId());
            }
            if (existing.source == ModelSource.PLATFORM) return existing;
            model.id = existing.id;
            model.name = existing.name;
            model.provider = existing.provider;
            model.modelType = existing.modelType;
            model.modelName = existing.modelName;
            model.url = existing.url;
            model.apiKey = existing.apiKey;
            model.supportsImage = existing.supportsImage;
            model.modelParam = existing.modelParam;
        }
        if (req.getProvider() != null) {
            model.provider = req.getProvider();
        }
        if (req.getModelType() != null) {
            model.modelType = req.getModelType();
        }
        if (req.getModelName() != null && !req.getModelName().trim().isEmpty()) {
            model.modelName = req.getModelName().trim();
        }
        if (req.getUrl() != null && !req.getUrl().trim().isEmpty()) {
            model.url = req.getUrl().trim();
        }
        if (req.getApiKey() != null && !req.getApiKey().trim().isEmpty()) {
            model.apiKey = req.getApiKey().trim();
        }
        if (model.provider == null || model.modelName == null) {
            throw new IllegalArgumentException("请提供 modelId 或完整的 provider/modelName");
        }
        return model;
    }

    /**
     * 归一 modelParam：非正数视为未配置，全空时返回 null（配置文件中不写空对象）。
     *
     * <p>返回新实例，避免直接修改调用方（请求体）对象。
     */
    private static ModelParam normalizeModelParam(ModelParam param) {
        if (param == null) {
            return null;
        }
        ModelParam normalized = new ModelParam();
        normalized.setMaxInputKTokens(param.getMaxInputKTokens());
        normalized.setMaxOutputKTokens(param.getMaxOutputKTokens());
        normalized.normalize();
        return normalized.isEmpty() ? null : normalized;
    }

    private static ModelConfigVo toVo(DesktopConfigStore.ModelConfig model) {
        ModelConfigVo vo = new ModelConfigVo();
        vo.setSource(model.source);
        vo.setId(model.id);
        DesktopConfigStore.PlatformModelConfig platform = model.platformModelConfig;
        if (model.source == ModelSource.PLATFORM && platform != null) {
            vo.setPriceLabel(platform.priceLabel);
        }
        vo.setName(model.name);
        vo.setProvider(model.provider);
        vo.setModelType(model.modelType);
        vo.setModelName(model.modelName);
        vo.setUrl(model.url);
        vo.setApiKey(model.apiKey);
        vo.setSupportsImage(model.supportsImage);
        vo.setModelParam(model.modelParam);
        vo.setCreateTime(model.createTime);
        vo.setModifyTime(model.modifyTime);
        return vo;
    }

    private static ModelConfigTestVo success(ModelConfigTestVo vo, String message) {
        vo.setSuccess(true);
        vo.setMessage(message);
        return vo;
    }

    private static ModelConfigTestVo failure(ModelConfigTestVo vo, String message) {
        vo.setSuccess(false);
        vo.setMessage(message);
        return vo;
    }

    private static String message(Throwable e) {
        return ModelCallDiagnostics.message(e);
    }
}
