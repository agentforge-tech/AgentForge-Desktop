package com.agentforge.backend.modules.apikey.service;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.*;
import com.agentforge.backend.domain.common.pager.*;
import com.agentforge.backend.modules.apikey.dao.*;
import com.agentforge.backend.modules.apikey.domain.pojo.*;
import com.agentforge.backend.modules.apikey.domain.vo.*;

import java.math.*;
import java.util.*;

public interface IApiKeyService {
    ApiKeyResetVo reset(Long userId);

    ApiKeyVo info(Long userId);
}
