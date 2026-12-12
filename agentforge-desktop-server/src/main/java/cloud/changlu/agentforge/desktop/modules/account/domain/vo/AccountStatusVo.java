package cloud.changlu.agentforge.desktop.modules.account.domain.vo;

import com.agentforge.backend.sdk.domain.vo.CreditVo;
import com.agentforge.backend.sdk.domain.vo.UserVo;

public class AccountStatusVo {
    public Boolean loggedIn;
    public UserVo user;
    public Boolean needsKey;
    public CreditVo credit;
}
