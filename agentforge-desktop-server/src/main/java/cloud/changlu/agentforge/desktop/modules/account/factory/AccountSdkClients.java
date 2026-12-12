package cloud.changlu.agentforge.desktop.modules.account.factory;

import com.agentforge.backend.sdk.SdkClientFactory;
import com.agentforge.backend.sdk.client.IApiKeyClient;
import com.agentforge.backend.sdk.client.IAuthClient;
import com.agentforge.backend.sdk.client.ICreditClient;
import com.agentforge.backend.sdk.client.IModelClient;

/**
 * 平台开放接口客户端统一工厂：按（后台地址, token）一次构建账号域所需的全部客户端，
 * 底层共享同一 RestTemplate 与鉴权拦截器；token 为空时构建匿名客户端（仅用于登录）。
 * 登录会话持有自己的客户端集合。
 *
 * @author changlu
 * @date 2026-12-10
 */
public class AccountSdkClients {
    private final IAuthClient authClient;
    private final ICreditClient creditClient;
    private final IApiKeyClient apiKeyClient;
    private final IModelClient modelClient;

    public AccountSdkClients(String baseUrl, String token) {
        SdkClientFactory factory = SdkClientFactory.builder()
                .baseUrl(baseUrl)
                .token(token)
                .buildFactory();
        this.authClient = factory.build(IAuthClient.class);
        this.creditClient = factory.build(ICreditClient.class);
        this.apiKeyClient = factory.build(IApiKeyClient.class);
        this.modelClient = factory.build(IModelClient.class);
    }

    /** 认证客户端：登录换取 JWT。 */
    public IAuthClient authClient() {
        return authClient;
    }

    /** 积分客户端：查询账户余额。 */
    public ICreditClient creditClient() {
        return creditClient;
    }

    /** 用户 Key 客户端：查询元信息与重置。 */
    public IApiKeyClient apiKeyClient() {
        return apiKeyClient;
    }

    /** 内置模型客户端：拉取平台模型投影。 */
    public IModelClient modelClient() {
        return modelClient;
    }
}
