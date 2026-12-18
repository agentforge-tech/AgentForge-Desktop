package cloud.changlu.agentforge.desktop.modules.account.service;

import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountLoginReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountRegisterReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountResetPasswordReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.vo.AccountConfigVo;
import cloud.changlu.agentforge.desktop.modules.account.domain.vo.AccountStatusVo;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.ModelConfig;

import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.AgentQueryReq;
import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ConfigUpdateReq;
import com.dtstack.ai.chat.sdk.domain.req.DesktopResourceReqs.ResourceQueryReq;
import com.dtstack.ai.chat.sdk.domain.vo.ApiKeyVo;
import com.dtstack.ai.chat.sdk.domain.vo.CreditVo;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopAgentConfigVo;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.KnowledgeOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.McpPluginOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.PluginMethodOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.PluginOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.RelAgentOption;
import com.dtstack.ai.chat.sdk.domain.vo.DesktopResourceDtos.SelectionPage;
import com.dtstack.knowledge.business.domain.agent.dto.AgentPublicPageQueryDTO;
import com.dtstack.knowledge.business.domain.agent.vo.AgentPublicPageVo;
import com.dtstack.knowledge.common.domain.common.pager.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 平台账号服务契约：统一管理桌面端与统一后台的账号会话、用户 Key 与内置模型。
 *
 * <p>安全边界：平台凭证（JWT、用户 API Key）只保存在本地运行时的加密会话中， 任何方法都不向渲染进程返回 token 或 Key 明文；渲染进程仅通过登录态、用户
 * 信息与积分等非敏感数据感知会话。
 *
 * @author changlu
 * @date 2026-12-10
 */
public interface IAccountService {

    /**
     * 平台接入开关（来自服务端 application.yml 的 agentforge.desktop.account.platform-enabled）。 false
     * 时登录、账号状态、平台模型均按未启用处理；供前端启动时拉取， 决定是否进入平台登录模式。后台根地址不向前端暴露，由服务端在登录时解析。
     */
    AccountConfigVo platformConfig();

    /** 会话变更版本号：登录、登出、Key 重置/写入、会话失效、平台模型刷新时递增。 供 DesktopConfigStore 与本地配置版本聚合，判断缓存是否需要重载。 */
    long revision();

    /**
     * 登录统一后台并建立本地会话。
     *
     * <p>后台根地址由服务端配置（agentforge.desktop.account.platform-base-url）解析， 请求只需携带账号密码。登录成功后凭证加密落盘；未显式携带
     * apiKey 且为同账号 重新登录时沿用旧 Key，否则自动在后台重置 Key 并写回会话。账号密码错误、 服务端未配置地址或网络不可达时抛出 {@link
     * IllegalArgumentException} （携带面向用户的提示信息）。
     */
    AccountStatusVo login(AccountLoginReq req);

    /** 注册平台账号。 */
    void register(AccountRegisterReq req);

    /** 发送注册邮箱验证码。 */
    void sendEmailCode(String email, String codeType);

    /** 通过邮箱验证码重置密码。 */
    void resetPassword(AccountResetPasswordReq req);

    /**
     * 返回账号状态。本地会话有效时附带用户信息、Key 缺失标记与积分 （积分会实时请求后台 credit 接口）；未登录或会话过期时仅返回 loggedIn=false， 不发起平台请求。
     */
    AccountStatusVo status();

    /** 查询当前登录账户的积分余额；未登录时抛出 {@link IllegalArgumentException}。 */
    CreditVo credit();

    /** 查询用户 Key 元信息（前缀、状态、最后使用时间等），响应不含 Key 明文。 */
    ApiKeyVo keyInfo();

    /** 在后台重置用户 Key 并写回本地会话。明文 Key 仅此一次可见， 重置后该账号其他设备的旧 Key 立即失效。 */
    void resetKey();

    /** 手动绑定用户 API Key（须以 sk- 开头），仅写入本地加密会话，不请求后台。 */
    void setKey(String apiKey);

    /** 退出登录：清空内存态（会话、平台模型缓存、SDK 客户端）并删除本地加密会话文件。 */
    void logout();

    /** 返回平台网关调用所需的用户 Key；会话无效或尚未绑定 Key 时抛出异常。 */
    String apiKey();

    /**
     * 返回平台内置模型投影，映射为本地 ModelConfig（source=PLATFORM、 网关地址 = baseUrl + /v1、不落盘 models.json）。每次调用都会从平台
     * 拉取最新列表；未登录或缺少 Token 时按会话已有数据兜底。
     */
    List<ModelConfig> models();

    /** 查询当前登录用户的桌面 Agent 平台资源配置。 */
    DesktopAgentConfigVo desktopAgentConfig();

    /** 更新平台桌面 Agent 资源配置。 */
    DesktopAgentConfigVo updateDesktopAgentConfig(ConfigUpdateReq req);

    PageResult<List<Map<String, Object>>> desktopKnowledgePage(Map<String, Object> query);

    PageResult<List<Map<String, Object>>> desktopPluginPage(Map<String, Object> query);

    PageResult<List<Map<String, Object>>> desktopMcpPage(Map<String, Object> query);

    PageResult<List<AgentPublicPageVo>> desktopAgentPage(AgentPublicPageQueryDTO query);

    /** 平台资源选择：知识库（我的 + 公开 + 已关联，支持已关联/未关联筛选）。 */
    SelectionPage<KnowledgeOption> desktopKnowledgeQuery(ResourceQueryReq query);

    /** 平台资源选择：HTTP 插件（我的 + 公开）。 */
    SelectionPage<PluginOption> desktopPluginQuery(ResourceQueryReq query);

    /** 平台资源选择：指定插件的方法列表。 */
    List<PluginMethodOption> desktopPluginMethods(Long pluginId);

    /** 平台资源选择：MCP 插件（我的 + 公开）。 */
    SelectionPage<McpPluginOption> desktopMcpQuery(ResourceQueryReq query);

    /** 平台资源选择：可关联 Agent（我的 + 开放的）。 */
    SelectionPage<RelAgentOption> desktopAgentQuery(AgentQueryReq query);
}
