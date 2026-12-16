package cloud.changlu.agentforge.desktop.modules.account.domain.vo;

import com.agentforge.backend.sdk.domain.vo.CreditVo;
import com.agentforge.backend.sdk.domain.vo.UserVo;

public class AccountStatusVo {
    public Boolean loggedIn;
    public UserVo user;
    public Boolean needsKey;
    public CreditVo credit;
    /** 仅登录响应返回：平台登录 JWT，由客户端本地保存并在后续请求中携带。 */
    public String token;
    /** 仅登录响应返回：Token 有效期（秒）。 */
    public Long expiresIn;
}
