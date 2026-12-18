package cloud.changlu.agentforge.desktop.modules.account.factory;

import com.dtstack.ai.chat.sdk.SdkClientFactory;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopAgentClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopKnowledgeClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopMcpClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopPluginClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopResourceCatalogClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IDesktopResourceToolClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IGatewayApiKeyClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IGatewayAuthClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IGatewayCreditClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IGatewayDesktopAgentClient;
import com.dtstack.ai.chat.sdk.feign.gateway.IGatewayModelClient;

/**
 * 平台开放接口客户端统一工厂：按（后台地址, token）一次构建账号域所需的全部客户端， 底层共享同一 RestTemplate 与鉴权拦截器；token 为空时构建匿名客户端（仅用于登录）。
 * 登录会话持有自己的客户端集合。
 *
 * @author changlu
 * @date 2026-12-10
 */
public class AccountSdkClients {
    private final IGatewayAuthClient authClient;
    private final IGatewayCreditClient creditClient;
    private final IGatewayApiKeyClient apiKeyClient;
    private final IGatewayModelClient modelClient;
    private final IGatewayDesktopAgentClient desktopAgentClient;
    private final IDesktopResourceToolClient desktopResourceToolClient;
    private final IDesktopKnowledgeClient desktopKnowledgeClient;
    private final IDesktopPluginClient desktopPluginClient;
    private final IDesktopMcpClient desktopMcpClient;
    private final IDesktopAgentClient desktopAgentCapabilityClient;
    private final IDesktopResourceCatalogClient desktopResourceCatalogClient;

    public AccountSdkClients(String baseUrl, String token) {
        SdkClientFactory factory =
                SdkClientFactory.builder().baseUrl(baseUrl).token(token).buildFactory();
        this.authClient = factory.build(IGatewayAuthClient.class);
        this.creditClient = factory.build(IGatewayCreditClient.class);
        this.apiKeyClient = factory.build(IGatewayApiKeyClient.class);
        this.modelClient = factory.build(IGatewayModelClient.class);
        this.desktopAgentClient = factory.build(IGatewayDesktopAgentClient.class);
        this.desktopResourceToolClient = factory.build(IDesktopResourceToolClient.class);
        this.desktopKnowledgeClient = factory.build(IDesktopKnowledgeClient.class);
        this.desktopPluginClient = factory.build(IDesktopPluginClient.class);
        this.desktopMcpClient = factory.build(IDesktopMcpClient.class);
        this.desktopAgentCapabilityClient = factory.build(IDesktopAgentClient.class);
        this.desktopResourceCatalogClient = factory.build(IDesktopResourceCatalogClient.class);
    }

    /** 认证客户端：登录换取 JWT。 */
    public IGatewayAuthClient authClient() {
        return authClient;
    }

    /** 积分客户端：查询账户余额。 */
    public IGatewayCreditClient creditClient() {
        return creditClient;
    }

    /** 用户 Key 客户端：查询元信息与重置。 */
    public IGatewayApiKeyClient apiKeyClient() {
        return apiKeyClient;
    }

    /** 内置模型客户端：拉取平台模型投影。 */
    public IGatewayModelClient modelClient() {
        return modelClient;
    }

    public IGatewayDesktopAgentClient desktopAgentClient() {
        return desktopAgentClient;
    }

    public IDesktopResourceToolClient desktopResourceToolClient() {
        return desktopResourceToolClient;
    }

    public IDesktopKnowledgeClient desktopKnowledgeClient() {
        return desktopKnowledgeClient;
    }

    public IDesktopPluginClient desktopPluginClient() {
        return desktopPluginClient;
    }

    public IDesktopMcpClient desktopMcpClient() {
        return desktopMcpClient;
    }

    public IDesktopAgentClient desktopAgentCapabilityClient() {
        return desktopAgentCapabilityClient;
    }

    public IDesktopResourceCatalogClient desktopResourceCatalogClient() {
        return desktopResourceCatalogClient;
    }
}
