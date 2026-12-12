package com.agentforge.backend.modules.apikey.service.impl;
import static com.agentforge.backend.common.platform.BusinessSupport.*;
import com.agentforge.backend.common.platform.*;import com.agentforge.backend.domain.common.pager.*;
import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;
import java.util.*;import java.math.*;
import com.agentforge.backend.modules.apikey.domain.vo.*;import com.agentforge.backend.modules.apikey.domain.pojo.*;import com.agentforge.backend.modules.apikey.dao.*;import com.agentforge.backend.modules.credit.dao.UserCreditDao;import com.agentforge.backend.modules.user.dao.UserDao;import com.agentforge.backend.modules.user.domain.pojo.UserPojo;import com.agentforge.backend.modules.apikey.service.IApiKeyService;
@Service public class ApiKeyServiceImpl implements IApiKeyService {

private final ApiKeyDao dao;private final UserCreditDao credits;private final UserDao users;private final Secrets secrets;
public ApiKeyServiceImpl(ApiKeyDao d,UserCreditDao c,UserDao u,Secrets s){dao=d;credits=c;users=u;secrets=s;}
@Transactional(rollbackFor=Exception.class) public ApiKeyResetVo reset(Long userId){UserPojo user=users.selectById(userId);if(user==null||Objects.equals(user.getIsDeleted(),1))throw PlatformException.bad("账号不存在");if(credits.lockByUserId(userId)==null)throw PlatformException.bad("积分账户不存在");String key=secrets.key();ApiKeyPojo p=dao.selectByUserId(userId);boolean fresh=p==null;if(fresh){p=new ApiKeyPojo();p.setUserId(userId);}p.setKeyHash(Secrets.hash(key));p.setKeyPrefix(key.substring(0,8));p.setStatus("ACTIVE");if(fresh)dao.insert(p);else dao.updateById(p);ApiKeyResetVo vo=new ApiKeyResetVo();vo.setApiKey(key);return vo;}
public ApiKeyVo info(Long userId){return copy(dao.selectByUserId(userId),ApiKeyVo.class);}

}