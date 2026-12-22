package com.agentforge.backend.modules.channel.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;
import static com.agentforge.backend.common.platform.BusinessSupport.copyNonNull;
import static com.agentforge.backend.common.platform.BusinessSupport.required;
import static com.agentforge.backend.common.platform.BusinessSupport.state;
import static com.agentforge.backend.common.platform.Values.num;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.common.platform.Secrets;
import com.agentforge.backend.common.platform.Values;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.dao.ChannelDao;
import com.agentforge.backend.modules.channel.dao.ChannelModelDao;
import com.agentforge.backend.modules.channel.domain.dto.ChannelDetailDto;
import com.agentforge.backend.modules.channel.domain.dto.ChannelPageQueryDto;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo;
import com.agentforge.backend.modules.channel.domain.req.ChannelChatTestReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelPageQueryReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelUpsertReq;
import com.agentforge.backend.modules.channel.domain.vo.ChannelChatTestVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelModelsVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelTestVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelVo;
import com.agentforge.backend.modules.channel.service.IChannelService;
import com.agentforge.backend.modules.gateway.util.AnthropicCodecUtil;
import com.agentforge.backend.modules.gateway.util.UpstreamUtil;
import com.agentforge.backend.modules.group.dao.GroupDao;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;

import com.agentforge.backend.utils.HttpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Resource;

/** 渠道配置管理：维护分组归属、协议及凭据，并提供不计费的连通性测试。 */
@Service
public class ChannelServiceImpl implements IChannelService {
    /** 默认请求超时：5 分钟。 */
    private static final int DEFAULT_TIMEOUT_MS = 300_000;

    @Resource
    private ChannelDao channelDao;

    @Resource
    private GroupDao groupDao;

    @Resource
    private ChannelModelDao channelModelDao;

    @Resource
    private Secrets secrets;

    @Resource
    private ObjectMapper json;

    /** 分页结果转换为管理端视图，不包含渠道密钥。 */
    @Override
    public PageResult<List<ChannelVo>> page(ChannelPageQueryReq req) {
        ChannelPageQueryDto model = copy(req, ChannelPageQueryDto.class);
        PageQuery<ChannelPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), model);
        int count = channelDao.getPageCount(model);
        List<ChannelVo> result = new ArrayList<ChannelVo>();
        if (count > 0) {
            for (ChannelDetailDto channel : channelDao.selectPageList(query)) {
                result.add(copy(channel, ChannelVo.class));
            }
        }
        return new PageResult<List<ChannelVo>>(result, count, query);
    }

    @Override
    public ChannelVo get(Long id) {
        return copy(requireChannel(id), ChannelVo.class);
    }

    /** 内部读取持久化实体，包含渠道密文，不通过 Service 接口对外暴露。 */
    private ChannelPojo requireChannel(Long id) {
        ChannelPojo channel = channelDao.selectById(id);
        if (channel == null || Objects.equals(channel.getIsDeleted(), 1)) {
            throw PlatformException.bad("记录不存在");
        }
        return channel;
    }

    /** 保留未提交字段；已有模型映射的渠道需先清理映射，才能变更所属分组。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChannelVo save(ChannelUpsertReq req) {
        required(req, "参数不能为空");
        ChannelPojo previous = req.getId() == null ? null : requireChannel(req.getId());
        ChannelPojo channel = previous == null ? new ChannelPojo() : copy(previous, ChannelPojo.class);
        copyNonNull(req, channel);
        required(channel.getGroupId(), "所属分组不能为空");
        GroupPojo group = groupDao.selectById(channel.getGroupId());
        if (group == null || Objects.equals(group.getIsDeleted(), 1)) {
            throw PlatformException.bad("分组不存在");
        }
        required(channel.getName(), "渠道名称不能为空");
        required(channel.getProvider(), "厂商不能为空");
        required(channel.getBaseUrl(), "渠道地址不能为空");
        Values.url(channel.getBaseUrl());
        if (channel.getProtocol() == null) {
            channel.setProtocol("OPENAI");
        }
        state(channel.getProtocol(), "OPENAI", "ANTHROPIC", "XINFERENCE");
        if (channel.getTimeoutMs() == null) {
            channel.setTimeoutMs(DEFAULT_TIMEOUT_MS);
        }
        if (channel.getTimeoutMs() < 1000 || channel.getTimeoutMs() > 600000) {
            throw PlatformException.bad("超时须为 1000~600000ms");
        }
        if (previous != null
                && !Objects.equals(previous.getGroupId(), channel.getGroupId())
                && channelModelDao.countByChannelId(channel.getId()) > 0) {
            throw PlatformException.bad("请先删除渠道映射再修改分组");
        }
        // 编辑时密钥留空保留原值；新增渠道必须提供密钥。
        if (req.getApiKey() != null && !req.getApiKey().trim().isEmpty()) {
            channel.setApiKeyCipher(secrets.encrypt(req.getApiKey()));
        }
        if (channel.getApiKeyCipher() == null) {
            throw PlatformException.bad("渠道密钥不能为空");
        }
        state(channel.getStatus(), "ACTIVE", "DISABLED", "OFFLINE");
        if (previous == null) {
            channelDao.insert(channel);
        } else {
            channelDao.updateById(channel);
        }
        return get(channel.getId());
    }

    /** 软删除渠道，后续路由查询将不再选中该渠道。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        requireChannel(id);
        channelDao.deleteById(id);
    }

    /** 探测上游 /models，HTTP 2xx 视为成功；网络或解密异常统一转换为失败结果。 */
    @Override
    public ChannelTestVo test(Long id) {
        ChannelPojo channel = requireChannel(id);
        ChannelTestVo result = new ChannelTestVo();
        try {
            Map<String, String> headers = authHeaders(channel);
            int httpStatus =
                    HttpUtil.probe(UpstreamUtil.apiRoot(channel.getBaseUrl()) + "/models", headers);
            result.setSuccess(httpStatus >= 200 && httpStatus < 300);
            result.setHttpStatus(httpStatus);
        } catch (Exception e) {
            result.setSuccess(false);
            result.setMessage("渠道连接失败");
        }
        return result;
    }

    /** 拉取上游 /models 模型列表：兼容 OpenAI 的 data[] 与 Anthropic 的 models[] 结构。 */
    @Override
    public ChannelModelsVo models(Long id) {
        ChannelPojo channel = requireChannel(id);
        ChannelModelsVo result = new ChannelModelsVo();
        try {
            Map<String, String> headers = authHeaders(channel);
            HttpUtil.HttpResult response =
                    HttpUtil.get(UpstreamUtil.apiRoot(channel.getBaseUrl()) + "/models", headers);
            InputStream body = response.body;
            try {
                String text = read(body);
                result.setHttpStatus(response.status);
                if (response.status < 200 || response.status >= 300) {
                    result.setSuccess(false);
                    result.setMessage("上游返回 HTTP " + response.status + "：" + brief(text));
                    return result;
                }
                JsonNode root = json.readTree(text);
                JsonNode list = root == null ? null : root.get("data");
                if (list == null || !list.isArray()) {
                    list = root == null ? null : root.get("models");
                }
                if (list == null || !list.isArray()) {
                    result.setSuccess(false);
                    result.setMessage("上游响应缺少模型列表：" + brief(text));
                    return result;
                }
                List<String> models = new ArrayList<String>();
                for (JsonNode item : list) {
                    String name = item.isTextual() ? item.asText() : item.path("id").asText();
                    if (name != null && !name.trim().isEmpty()) {
                        models.add(name);
                    }
                }
                result.setSuccess(true);
                result.setModels(models);
            } finally {
                closeQuietly(body);
            }
        } catch (Exception e) {
            result.setSuccess(false);
            result.setMessage("拉取模型失败：" + e.getMessage());
        }
        return result;
    }

    /** 使用指定上游模型发起一次真实 chat 调用（默认问题「你好」），验证渠道可用性。 */
    @Override
    public ChannelChatTestVo chatTest(Long id, ChannelChatTestReq req) {
        ChannelPojo channel = requireChannel(id);
        ChannelChatTestVo result = new ChannelChatTestVo();
        String model = req == null ? null : req.getModel();
        if (model == null || model.trim().isEmpty()) {
            result.setSuccess(false);
            result.setMessage("请填写模型名称");
            return result;
        }
        model = model.trim();
        String prompt =
                req.getPrompt() == null || req.getPrompt().trim().isEmpty()
                        ? "你好"
                        : req.getPrompt().trim();
        int maxTokens =
                req.getMaxTokens() == null || req.getMaxTokens() < 1
                        ? 64
                        : Math.min(req.getMaxTokens(), 4096);
        result.setModel(model);
        long start = System.currentTimeMillis();
        try {
            Map<String, String> headers = authHeaders(channel);
            boolean anthropic = UpstreamUtil.isAnthropic(channel.getProtocol());
            ObjectNode body = json.createObjectNode();
            body.put("model", model);
            body.put("stream", false);
            body.put("max_tokens", maxTokens);
            body.putArray("messages")
                    .addObject()
                    .put("role", "user")
                    .put("content", prompt);
            // Xinference 部署常默认开启思考，正文会被放进 reasoning_content 导致探活拿不到内容
            if (UpstreamUtil.isXinference(channel.getProtocol())) {
                UpstreamUtil.applyXinferenceThinking(body, true);
            }
            if (anthropic) {
                body = AnthropicCodecUtil.request(json, body, maxTokens);
            }
            String url =
                    UpstreamUtil.apiRoot(channel.getBaseUrl())
                            + UpstreamUtil.chatPath(channel.getProtocol());
            HttpUtil.HttpResult response =
                    HttpUtil.post(url, headers, body.toString(), num(channel.getTimeoutMs()));
            InputStream in = response.body;
            try {
                String text = read(in);
                result.setHttpStatus(response.status);
                result.setLatencyMs(System.currentTimeMillis() - start);
                if (response.status < 200 || response.status >= 300) {
                    result.setSuccess(false);
                    result.setMessage("上游返回 HTTP " + response.status + "：" + brief(text));
                    return result;
                }
                JsonNode parsed = json.readTree(text);
                if (parsed == null || !parsed.isObject() || parsed.has("error")) {
                    result.setSuccess(false);
                    result.setMessage("上游响应无效：" + brief(text));
                    return result;
                }
                if (anthropic) {
                    parsed = AnthropicCodecUtil.response(json, (ObjectNode) parsed, model, "test");
                }
                // 未关闭思考的 Xinference 会把正文放在 reasoning_content，归位后才能取到内容
                if (UpstreamUtil.isXinference(channel.getProtocol())) {
                    UpstreamUtil.relocateXinferenceReasoning((ObjectNode) parsed);
                }
                String content = parsed.path("choices").path(0).path("message").path("content").asText("");
                result.setSuccess(true);
                result.setContent(content);
                return result;
            } finally {
                closeQuietly(in);
            }
        } catch (Exception e) {
            result.setSuccess(false);
            result.setLatencyMs(System.currentTimeMillis() - start);
            result.setMessage("调用失败：" + e.getMessage());
            return result;
        }
    }

    /** 按渠道协议解密密钥并生成上游鉴权头。 */
    private Map<String, String> authHeaders(ChannelPojo channel) {
        return UpstreamUtil.authHeaders(
                channel.getProtocol(), secrets.decrypt(channel.getApiKeyCipher()));
    }

    /** 读取上游响应流为 UTF-8 字符串。 */
    private String read(InputStream in) throws java.io.IOException {
        if (in == null) {
            return "";
        }
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, n);
        }
        return new String(buffer.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    /** 截断上游响应，避免错误信息过长。 */
    private String brief(String text) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        return value.length() > 500 ? value.substring(0, 500) + "..." : value;
    }

    private void closeQuietly(InputStream in) {
        if (in != null) {
            try {
                in.close();
            } catch (java.io.IOException ignored) {
            }
        }
    }
}
