package cloud.changlu.agentforge.desktop.modules.account.domain.req;

/** 登录请求只携带凭证；后台根地址由服务端配置（agentforge.desktop.account.platform-base-url）解析。 */
public class AccountLoginReq {
    public String username;
    public String password;
    public String apiKey;
    public Boolean resetKey;
}
