package com.agentforge.backend.modules.apikey.service;
import static com.agentforge.backend.common.platform.BusinessSupport.*;
import com.agentforge.backend.common.platform.*;import com.agentforge.backend.domain.common.pager.*;
import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;
import java.util.*;import java.math.*;
import com.agentforge.backend.modules.apikey.domain.vo.*;import com.agentforge.backend.modules.apikey.domain.pojo.*;import com.agentforge.backend.modules.apikey.dao.*;import com.agentforge.backend.modules.credit.dao.UserCreditDao;import com.agentforge.backend.modules.user.dao.UserDao;import com.agentforge.backend.modules.user.domain.pojo.UserPojo;public interface IApiKeyService {ApiKeyResetVo reset(Long userId);ApiKeyVo info(Long userId);}