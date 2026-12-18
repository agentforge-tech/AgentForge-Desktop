package cloud.changlu.agentforge.desktop.modules.account.domain.vo;

public class AccountConfigVo {
    public Boolean enabled;

    /** 平台 Web 根地址：用于工作台内嵌 AgentHub 页面，不包含 /open/v1 等接口前缀。 */
    public String platformBaseUrl;

    /** 平台 Web 页面根地址：默认 http://127.0.0.1:81，前端拼接 #/openAgent 使用。 */
    public String platformWebBaseUrl;
}
