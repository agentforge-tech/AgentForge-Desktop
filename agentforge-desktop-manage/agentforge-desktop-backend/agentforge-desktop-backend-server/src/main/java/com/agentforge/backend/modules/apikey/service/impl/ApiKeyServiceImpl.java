package com.agentforge.backend.modules.apikey.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.common.platform.Secrets;
import com.agentforge.backend.modules.apikey.dao.ApiKeyDao;
import com.agentforge.backend.modules.apikey.domain.pojo.ApiKeyPojo;
import com.agentforge.backend.modules.apikey.domain.vo.ApiKeyResetVo;
import com.agentforge.backend.modules.apikey.domain.vo.ApiKeyVo;
import com.agentforge.backend.modules.apikey.service.IApiKeyService;
import com.agentforge.backend.modules.credit.dao.UserCreditDao;
import com.agentforge.backend.modules.user.dao.UserDao;
import com.agentforge.backend.modules.user.domain.pojo.UserPojo;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

import javax.annotation.Resource;

@Service
public class ApiKeyServiceImpl implements IApiKeyService {

    @Resource
    private ApiKeyDao apiKeyDao;

    @Resource
    private UserCreditDao userCreditDao;

    @Resource
    private UserDao userDao;

    @Resource
    private Secrets secrets;

    @Transactional(rollbackFor = Exception.class)
    public ApiKeyResetVo reset(Long userId) {
        UserPojo user = userDao.selectById(userId);
        if (user == null || Objects.equals(user.getIsDeleted(), 1)) {
            throw PlatformException.bad("账号不存在");
        }
        if (userCreditDao.lockByUserId(userId) == null) {
            throw PlatformException.bad("积分账户不存在");
        }

        String key = secrets.key();
        ApiKeyPojo apiKey = new ApiKeyPojo();
        apiKey.setKeyHash(Secrets.hash(key));
        apiKey.setKeyPrefix(key.substring(0, 8));
        apiKey.setStatus("ACTIVE");

        ApiKeyPojo existingApiKey = apiKeyDao.selectByUserId(userId);
        if (existingApiKey == null) {
            apiKey.setUserId(userId);
            apiKeyDao.insert(apiKey);
        } else {
            apiKey.setId(existingApiKey.getId());
            apiKeyDao.updateById(apiKey);
        }

        ApiKeyResetVo result = new ApiKeyResetVo();
        result.setApiKey(key);
        return result;
    }

    public ApiKeyVo info(Long userId) {
        return copy(apiKeyDao.selectByUserId(userId), ApiKeyVo.class);
    }
}
