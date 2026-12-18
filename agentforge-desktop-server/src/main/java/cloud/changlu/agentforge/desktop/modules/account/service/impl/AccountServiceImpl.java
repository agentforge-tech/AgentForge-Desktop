package cloud.changlu.agentforge.desktop.modules.account.service.impl;

import cloud.changlu.agentforge.desktop.config.DesktopProperties;
import cloud.changlu.agentforge.desktop.modules.account.context.AccountTokenContext;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountLoginReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountRegisterReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountResetPasswordReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.vo.AccountConfigVo;
import cloud.changlu.agentforge.desktop.modules.account.domain.vo.AccountStatusVo;
import cloud.changlu.agentforge.desktop.modules.account.factory.AccountSdkClients;
import cloud.changlu.agentforge.desktop.modules.account.service.AccountUnauthorizedException;
import cloud.changlu.agentforge.desktop.modules.account.service.IAccountService;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelSource;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.ModelConfig;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformModelConfig;
import cloud.changlu.agentforge.model.registry.enums.LlmEnum;

import com.dtstack.ai.chat.sdk.SdkException;
import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ConfigUpdateReq;
import com.dtstack.ai.chat.sdk.domain.req.GatewayLoginReq;
import com.dtstack.ai.chat.sdk.domain.req.GatewayRegisterReq;
import com.dtstack.ai.chat.sdk.domain.req.GatewayResetPasswordReq;
import com.dtstack.ai.chat.sdk.domain.vo.*;
import com.dtstack.knowledge.business.domain.agent.dto.AgentPublicPageQueryDTO;
import com.dtstack.knowledge.business.domain.agent.vo.AgentPublicPageVo;
import com.dtstack.knowledge.common.domain.common.pager.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * 平台账号服务实现。
 *
 * <p>平台接入开关与后台根地址来自 application.yml（agentforge.desktop.account.*）：
 * 前端只需感知开关，登录只提交账号密码，后台地址由本实现解析，不向前端暴露。
 *
 * <p>{@link AccountSession} 负责跨进程恢复账号资料与用户 Key；平台登录 JWT 不落盘， 由客户端本地保存并在每次请求的 Authorization
 * 头携带，账号层按当前请求透传给平台接口。 JWT 失效或后台拒绝会话时，保留用户 Key 供同账号重新登录时沿用。
 *
 * <p>会话中有两种凭据：JWT 用于模型列表、积分等后台接口（客户端持有并随请求透传）； 用户 API Key 用于网关的模型调用（加密存于本地会话），模型列表只提供模型标识、能力和价格信息。
 *
 * @author changlu
 * @date 2026-12-10
 */
@Service
public class AccountServiceImpl implements IAccountService {
    private static final long DEFAULT_TOKEN_EXPIRE_SECONDS = 86400L;

    private final DesktopProperties properties;
    private final AccountSessionStore sessions;

    /** 登录、登出、Key 变更或会话失效时递增，供 DesktopConfigStore 感知运行配置变化。 */
    private volatile long revision;

    /** 加密保存的会话。JWT 过期后，账号资料仍可用于判断是否沿用用户 Key。 */
    private volatile AccountSession session;

    public AccountServiceImpl(DesktopProperties p, ObjectMapper j) {
        properties = p;
        sessions = new AccountSessionStore(p, j);
    }

    @Override
    public AccountConfigVo platformConfig() {
        AccountConfigVo out = new AccountConfigVo();
        out.enabled = properties.getAccount().isPlatformEnabled();
        String base = text(properties.getAccount().getPlatformBaseUrl()).trim();
        out.platformBaseUrl = base.replaceAll("/+$", "");
        String webBase = text(properties.getAccount().getPlatformWebBaseUrl()).trim();
        out.platformWebBaseUrl =
                (webBase.isEmpty() ? "http://127.0.0.1:81" : webBase).replaceAll("/+$", "");
        return out;
    }

    @Override
    public long revision() {
        return revision;
    }

    private interface PlatformCall<T> {
        T run();
    }

    /** 后台拒绝已登录请求时，将当前会话标记为失效并交由前端清理本地 Token 后重新登录。 */
    private <T> T invoke(AccountSession current, PlatformCall<T> call) {
        try {
            return call.run();
        } catch (SdkException e) {
            if (current != null && e.isUnauthorized()) {
                expire(current);
                throw new AccountUnauthorizedException("登录已失效或账号已禁用，请重新登录");
            }
            throw new IllegalArgumentException(e.getMessage());
        } catch (FeignException e) {
            if (current != null && (e.status() == 401 || e.status() == 403)) {
                expire(current);
                throw new AccountUnauthorizedException("登录已失效或账号已禁用，请重新登录");
            }
            if (e.status() == 404) {
                throw new IllegalArgumentException("平台接口不存在，请检查后台版本");
            }
            throw new IllegalArgumentException("平台请求失败，请稍后重试");
        }
    }

    private AccountSession activeSession() {
        AccountSession current = session;
        if (!platformEnabled() || current == null || !current.valid) return null;
        return current;
    }

    private AccountSession requireSession() {
        AccountSession current = activeSession();
        if (current == null) throw new IllegalArgumentException("请先登录模型管理平台");
        return current;
    }

    private String requireToken() {
        String token = AccountTokenContext.current();
        if (token.isEmpty()) {
            throw new AccountUnauthorizedException("登录已失效，请重新登录");
        }
        return token;
    }

    private synchronized void expire(AccountSession current) {
        if (session == current && current.valid) {
            current.valid = false;
            current.models = Collections.emptyList();
            revision++;
        }
    }

    private boolean platformEnabled() {
        return properties.getAccount().isPlatformEnabled();
    }

    private synchronized void load() {
        if (session == null) session = sessions.read();
    }

    private synchronized void saveSession(AccountSession next) {
        sessions.write(next);
        session = next;
        revision++;
    }

    @Override
    public AccountStatusVo login(AccountLoginReq req) {
        if (!platformEnabled()) throw new IllegalArgumentException("平台功能未启用");
        String base = rootUrl(properties.getAccount().getPlatformBaseUrl());
        load();
        LoginVo result =
                invoke(
                        null,
                        () ->
                                new AccountSdkClients(base, null)
                                        .authClient()
                                        .login(
                                                new GatewayLoginReq(
                                                        text(req.username), text(req.password))));
        if (result.user != null) {
            result.user.avatar = normalizeAvatar(base, result.user.avatar);
        }
        String apiKey = resolveApiKey(req, base, result);
        AccountSession saved = buildSession(base, result, apiKey);
        saveSession(saved);
        AccountStatusVo out = new AccountStatusVo();
        out.loggedIn = true;
        out.user = saved.user;
        out.needsKey = text(saved.apiKey).isEmpty();
        String token = text(result.token);
        out.token = token;
        out.expiresIn = tokenExpireSeconds(result);
        out.credit = credit(saved, token);
        return out;
    }

    @Override
    public void register(AccountRegisterReq req) {
        if (!platformEnabled()) throw new IllegalArgumentException("平台功能未启用");
        if (req == null) throw new IllegalArgumentException("注册信息不能为空");
        String base = rootUrl(properties.getAccount().getPlatformBaseUrl());
        String email = text(req.getEmail()).trim();
        String username = text(req.getUsername()).trim();
        if (username.isEmpty()) username = email;
        GatewayRegisterReq sdkReq =
                new GatewayRegisterReq(
                        username,
                        email,
                        text(req.getNickname()).trim(),
                        text(req.getPassword()),
                        text(req.getConfirmPassword()),
                        text(req.getEmailCode()).trim());
        invoke(
                null,
                () -> {
                    new AccountSdkClients(base, null).authClient().register(sdkReq);
                    return null;
                });
    }

    @Override
    public void sendEmailCode(String email, String codeType) {
        if (!platformEnabled()) throw new IllegalArgumentException("平台功能未启用");
        String base = rootUrl(properties.getAccount().getPlatformBaseUrl());
        String resolved =
                codeType == null || codeType.trim().isEmpty() ? "REGISTER" : codeType.trim();
        invoke(
                null,
                () -> {
                    new AccountSdkClients(base, null).authClient().sendEmailCode(email, resolved);
                    return null;
                });
    }

    @Override
    public void resetPassword(AccountResetPasswordReq req) {
        if (!platformEnabled()) throw new IllegalArgumentException("平台功能未启用");
        if (req == null) throw new IllegalArgumentException("重置信息不能为空");
        String base = rootUrl(properties.getAccount().getPlatformBaseUrl());
        GatewayResetPasswordReq sdkReq =
                new GatewayResetPasswordReq(
                        text(req.getEmail()).trim(),
                        text(req.getEmailCode()).trim(),
                        text(req.getPassword()),
                        text(req.getConfirmPassword()));
        invoke(
                null,
                () -> {
                    new AccountSdkClients(base, null).authClient().resetPassword(sdkReq);
                    return null;
                });
    }

    @Override
    public AccountStatusVo status() {
        load();
        AccountStatusVo out = new AccountStatusVo();
        AccountSession current = activeSession();
        if (current == null) {
            out.loggedIn = false;
            return out;
        }
        String token = AccountTokenContext.current();
        if (token.isEmpty()) {
            out.loggedIn = false;
            return out;
        }
        out.loggedIn = true;
        out.user = current.user;
        out.needsKey = text(current.apiKey).isEmpty();
        try {
            out.credit = credit(current, token);
        } catch (AccountUnauthorizedException e) {
            throw e;
        } catch (IllegalArgumentException ignored) {
            // 积分查询失败不影响登录态展示，前端按无积分兜底。
        }
        return out;
    }

    @Override
    public CreditVo credit() {
        AccountSession current = requireSession();
        return credit(current, requireToken());
    }

    private CreditVo credit(AccountSession current, String token) {
        return invoke(current, () -> current.clients(token).creditClient().credit());
    }

    @Override
    public ApiKeyVo keyInfo() {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(current, () -> current.clients(token).apiKeyClient().apiKeyInfo());
    }

    @Override
    public void resetKey() {
        AccountSession current = requireSession();
        String token = requireToken();
        ApiKeyResetVo r =
                invoke(current, () -> current.clients(token).apiKeyClient().resetApiKey());
        saveKey(current, r == null ? "" : text(r.apiKey));
    }

    @Override
    public void setKey(String key) {
        AccountSession current = requireSession();
        if (key == null || !key.startsWith("sk-"))
            throw new IllegalArgumentException("请输入用户 API Key");
        saveKey(current, key.trim());
    }

    private synchronized void saveKey(AccountSession current, String key) {
        if (requireSession() != current) {
            throw new IllegalArgumentException("登录账号已变更，请重试");
        }
        current.apiKey = key;
        sessions.write(current);
        revision++;
    }

    @Override
    public synchronized void logout() {
        sessions.clear();
        session = null;
        revision++;
    }

    /** 获取当前会话的用户 API Key，供桌面服务调用平台网关。 */
    @Override
    public String apiKey() {
        String key = text(requireSession().apiKey);
        if (key.isEmpty()) throw new IllegalArgumentException("请在账号设置中填写或重置用户 API Key");
        return key;
    }

    @Override
    public List<ModelConfig> models() {
        AccountSession current = activeSession();
        if (current == null) return Collections.emptyList();
        synchronized (current) {
            if (activeSession() != current) return Collections.emptyList();
            String token = AccountTokenContext.current();
            // 未携带登录 Token 时无法请求平台，回退到当前会话已拉取的模型。
            if (token.isEmpty()) return new ArrayList<>(current.models);
            // 每次调用都从平台拉取最新模型列表，不使用本地时间缓存。
            current.models =
                    projectModels(
                            invoke(current, () -> current.clients(token).modelClient().models()),
                            current.baseUrl);
            return activeSession() == current
                    ? new ArrayList<>(current.models)
                    : Collections.emptyList();
        }
    }

    @Override
    public DesktopAgentConfigVo desktopAgentConfig() {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current, () -> current.clients(token).desktopAgentClient().getDesktopAgentConfig());
    }

    @Override
    public DesktopAgentConfigVo updateDesktopAgentConfig(ConfigUpdateReq req) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () -> current.clients(token).desktopAgentClient().updateDesktopAgentConfig(req));
    }

    @Override
    public PageResult<List<Map<String, Object>>> desktopKnowledgePage(Map<String, Object> query) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () -> current.clients(token).desktopResourceCatalogClient().knowledgePage(query));
    }

    @Override
    public PageResult<List<Map<String, Object>>> desktopPluginPage(Map<String, Object> query) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () -> current.clients(token).desktopResourceCatalogClient().pluginPage(query));
    }

    @Override
    public PageResult<List<Map<String, Object>>> desktopMcpPage(Map<String, Object> query) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () -> current.clients(token).desktopResourceCatalogClient().mcpPage(query));
    }

    @Override
    public PageResult<List<AgentPublicPageVo>> desktopAgentPage(AgentPublicPageQueryDTO query) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () -> current.clients(token).desktopResourceCatalogClient().agentPage(query));
    }

    @Override
    public com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.SelectionPage<
                    com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.KnowledgeOption>
            desktopKnowledgeQuery(
                    com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ResourceQueryReq query) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () -> current.clients(token).desktopResourceCatalogClient().queryKnowledge(query));
    }

    @Override
    public com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.SelectionPage<
                    com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.PluginOption>
            desktopPluginQuery(
                    com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ResourceQueryReq query) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () -> current.clients(token).desktopResourceCatalogClient().queryPlugins(query));
    }

    @Override
    public List<com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.PluginMethodOption>
            desktopPluginMethods(Long pluginId) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () ->
                        current.clients(token)
                                .desktopResourceCatalogClient()
                                .pluginMethods(pluginId));
    }

    @Override
    public com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.SelectionPage<
                    com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.McpPluginOption>
            desktopMcpQuery(
                    com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ResourceQueryReq query) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () -> current.clients(token).desktopResourceCatalogClient().queryMcp(query));
    }

    @Override
    public com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.SelectionPage<
                    com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.RelAgentOption>
            desktopAgentQuery(
                    com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.AgentQueryReq query) {
        AccountSession current = requireSession();
        String token = requireToken();
        return invoke(
                current,
                () -> current.clients(token).desktopResourceCatalogClient().queryAgents(query));
    }

    /** 平台内置模型稳定 ID：编码 SHA-256 前 48 位取负，避开本地自增正数 ID 且在 JS 安全整数范围内。 */
    public static long modelId(String code) {
        try {
            byte[] b =
                    MessageDigest.getInstance("SHA-256")
                            .digest(code.getBytes(StandardCharsets.UTF_8));
            long value = 0;
            for (int i = 0; i < 6; i++) value = (value << 8) | (b[i] & 255);
            return -(value + 1);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 将平台返回的相对头像地址补全为可被本地渲染进程直接访问的绝对地址。 */
    private static String normalizeAvatar(String base, String avatar) {
        if (avatar == null || avatar.trim().isEmpty()) return "";
        String value = avatar.trim();
        if (value.startsWith("http://")
                || value.startsWith("https://")
                || value.startsWith("data:")) {
            return value;
        }
        return base + (value.startsWith("/") ? value : "/" + value);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    /** 校验并归一化后台根地址：http(s)、不含 userInfo/query/fragment、去尾部斜杠。 */
    private static String rootUrl(String value) {
        String base = text(value).trim().replaceAll("/+$", "");
        try {
            java.net.URI u = java.net.URI.create(base);
            if ((!"http".equals(u.getScheme()) && !"https".equals(u.getScheme()))
                    || u.getHost() == null
                    || u.getUserInfo() != null
                    || u.getQuery() != null
                    || u.getFragment() != null) throw new Exception();
        } catch (Exception e) {
            throw new IllegalArgumentException("请配置有效的后台根地址");
        }
        return base;
    }

    /** 显式请求重置时直接换 Key。其他登录优先使用请求中的 Key，其次沿用同账号同后台的 Key，缺失时向后台重置。 */
    private String resolveApiKey(AccountLoginReq req, String base, LoginVo result) {
        String key = text(req.apiKey).trim();
        if (key.isEmpty()) key = carryoverApiKey(base, result);
        if (Boolean.TRUE.equals(req.resetKey) || key.isEmpty()) {
            String token = text(result.token);
            ApiKeyResetVo reset =
                    invoke(
                            null,
                            () -> new AccountSdkClients(base, token).apiKeyClient().resetApiKey());
            key = reset == null || reset.apiKey == null ? "" : reset.apiKey;
        }
        return key;
    }

    /** 同账号同后台重新登录时沿用旧会话的用户 Key；否则返回空。 */
    private String carryoverApiKey(String base, LoginVo result) {
        AccountSession previous = session;
        boolean same =
                previous != null
                        && base.equals(previous.baseUrl)
                        && result.user != null
                        && result.user.id != null
                        && previous.user != null
                        && previous.user.id != null
                        && previous.user.id.longValue() == result.user.id.longValue();
        return same ? text(previous.apiKey) : "";
    }

    private static long tokenExpireSeconds(LoginVo result) {
        return result.expiresIn == null
                ? DEFAULT_TOKEN_EXPIRE_SECONDS
                : result.expiresIn.longValue();
    }

    /** 本地会话只保存账号资料与模型网关用户 API Key；登录 JWT 由客户端保存。 */
    private AccountSession buildSession(String base, LoginVo result, String apiKey) {
        AccountSession s = new AccountSession();
        s.baseUrl = base;
        s.user = result.user;
        s.apiKey = apiKey;
        return s;
    }

    /** 将后台下发的可用模型转换为工作台模型选项，保留平台数据库 ID 和桌面运行时 ID。 */
    private List<ModelConfig> projectModels(ModelProjectionListVo data, String baseUrl) {
        List<ModelConfig> next = new ArrayList<ModelConfig>();
        Set<Long> ids = new HashSet<Long>();
        List<ModelProjectionVo> items =
                data == null || data.models == null
                        ? Collections.<ModelProjectionVo>emptyList()
                        : data.models;
        for (ModelProjectionVo n : items) {
            PlatformModelConfig platform = new PlatformModelConfig();
            platform.modelId = n.modelId;
            platform.code = text(n.code);
            platform.free = Boolean.TRUE.equals(n.free);
            platform.priceLabel = text(n.priceLabel);
            platform.supportsTool = Boolean.TRUE.equals(n.supportsTool);
            platform.tags = n.tags;

            ModelConfig m = new ModelConfig();
            m.source = ModelSource.PLATFORM;
            m.platformModelConfig = platform;
            // 指定的一个模型编码对应一个稳定的负数 ID，避免与本地自增正数 ID 冲突。
            m.id = modelId(platform.code);
            if (!ids.add(m.id)) throw new IllegalArgumentException("内置模型 ID 冲突");
            m.name = text(n.displayName);
            m.provider = LlmEnum.OPENAI.getCode();
            m.modelName = platform.code;
            // 桌面端用 OpenAI 兼容协议调用网关，渠道协议由网关处理。
            m.url = baseUrl + "/v1";
            // 列表字段留空，用户 Key 保存在本地会话。实际调用时由 DesktopConfigStore.effectiveApiKey() 读取。
            m.apiKey = "";
            m.supportsImage = Boolean.TRUE.equals(n.supportsImage);
            next.add(m);
        }
        return next;
    }
}
