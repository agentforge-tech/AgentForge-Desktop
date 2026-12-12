package cloud.changlu.agentforge.desktop.modules.account.service.impl;

import cloud.changlu.agentforge.desktop.config.DesktopProperties;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountLoginReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.vo.AccountConfigVo;
import cloud.changlu.agentforge.desktop.modules.account.domain.vo.AccountStatusVo;
import cloud.changlu.agentforge.desktop.modules.account.factory.AccountSdkClients;
import cloud.changlu.agentforge.desktop.modules.account.service.IAccountService;
import cloud.changlu.agentforge.desktop.modules.model.domain.ModelSource;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.ModelConfig;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformModelConfig;
import cloud.changlu.agentforge.model.registry.enums.LlmEnum;
import com.agentforge.backend.sdk.SdkException;
import com.agentforge.backend.sdk.domain.vo.*;

import com.fasterxml.jackson.databind.ObjectMapper;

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
 * <p>{@link AccountSession} 负责跨进程恢复登录。SDK 客户端和模型缓存随会话更新。
 * JWT 到期或后台拒绝会话时，保留用户 Key 供同账号重新登录时沿用。
 *
 * <p>会话中有两种凭据：JWT 用于模型列表、积分等后台接口；用户 API Key 用于网关的模型调用。
 * 两种凭据都存于本地会话，模型列表只提供模型标识、能力和价格信息。
 *
 * @author changlu
 * @date 2026-12-10
 */
@Service
public class AccountServiceImpl implements IAccountService {
    private static final long DEFAULT_TOKEN_EXPIRE_SECONDS = 86400L;
    private static final long MODEL_CACHE_MILLIS = 30_000L;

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
        return out;
    }

    @Override
    public long revision() {
        return revision;
    }

    private interface PlatformCall<T> {
        T run();
    }

    /** 后台拒绝已登录请求时，仅将该请求使用的会话标记为失效。 */
    private <T> T invoke(AccountSession current, PlatformCall<T> call) {
        try {
            return call.run();
        } catch (SdkException e) {
            if (current != null && e.isUnauthorized()) {
                expire(current);
                throw new IllegalArgumentException("登录已失效或账号已禁用，请重新登录");
            }
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private AccountSession activeSession() {
        AccountSession current = session;
        if (!platformEnabled() || current == null) return null;
        if (current.expiresAt <= System.currentTimeMillis()) {
            expire(current);
            return null;
        }
        return current;
    }

    private AccountSession requireSession() {
        AccountSession current = activeSession();
        if (current == null) throw new IllegalArgumentException("请先登录模型管理平台");
        return current;
    }

    private synchronized void expire(AccountSession current) {
        if (session == current && current.expiresAt != 0) {
            current.expiresAt = 0;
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
        LoginVo result = invoke(null, () -> new AccountSdkClients(base, null)
                .authClient().login(text(req.username), text(req.password)));
        String apiKey = resolveApiKey(req, base, result);
        saveSession(buildSession(base, result, apiKey));
        return status();
    }

    @Override
    public AccountStatusVo status() {
        load();
        AccountStatusVo out = new AccountStatusVo();
        AccountSession current = activeSession();
        out.loggedIn = current != null;
        if (current != null) {
            out.user = current.user;
            out.needsKey = text(current.apiKey).isEmpty();
            out.credit = credit(current);
        }
        return out;
    }

    @Override
    public CreditVo credit() {
        return credit(requireSession());
    }

    private CreditVo credit(AccountSession current) {
        return invoke(current, () -> current.clients().creditClient().credit());
    }

    @Override
    public ApiKeyVo keyInfo() {
        AccountSession current = requireSession();
        return invoke(current, () -> current.clients().apiKeyClient().apiKeyInfo());
    }

    @Override
    public void resetKey() {
        AccountSession current = requireSession();
        ApiKeyResetVo r = invoke(current, () -> current.clients().apiKeyClient().resetApiKey());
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
            if (System.currentTimeMillis() - current.modelsFetchedAt > MODEL_CACHE_MILLIS) {
                current.models = projectModels(
                        invoke(current, () -> current.clients().modelClient().models()), current.baseUrl);
                current.modelsFetchedAt = System.currentTimeMillis();
            }
            return activeSession() == current ? new ArrayList<>(current.models) : Collections.emptyList();
        }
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
            ApiKeyResetVo reset = invoke(null, () ->
                    new AccountSdkClients(base, result.token).apiKeyClient().resetApiKey());
            key = reset == null || reset.apiKey == null ? "" : reset.apiKey;
        }
        return key;
    }

    /** 同账号同后台重新登录时沿用旧会话的用户 Key；否则返回空。 */
    private String carryoverApiKey(String base, LoginVo result) {
        AccountSession previous = session;
        boolean same = previous != null
                && base.equals(previous.baseUrl)
                && result.user != null && result.user.id != null
                && previous.user != null && previous.user.id != null
                && previous.user.id.longValue() == result.user.id.longValue();
        return same ? text(previous.apiKey) : "";
    }

    /** 将后台接口的登录 JWT 和模型网关的用户 API Key 一起存入本地会话。 */
    private AccountSession buildSession(String base, LoginVo result, String apiKey) {
        AccountSession s = new AccountSession();
        s.baseUrl = base;
        s.token = text(result.token);
        long expires =
                result.expiresIn == null ? DEFAULT_TOKEN_EXPIRE_SECONDS : result.expiresIn.longValue();
        s.expiresAt = System.currentTimeMillis() + expires * 1000;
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
