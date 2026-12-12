package com.agentforge.backend.modules.credit.service;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.*;
import com.agentforge.backend.domain.common.pager.*;
import com.agentforge.backend.modules.credit.dao.*;
import com.agentforge.backend.modules.credit.domain.dto.*;
import com.agentforge.backend.modules.credit.domain.pojo.*;
import com.agentforge.backend.modules.credit.domain.req.*;
import com.agentforge.backend.modules.credit.domain.vo.*;

import java.math.*;
import java.util.*;

public interface ICreditService {
    CreditVo account(Long userId);

    void add(Long userId, CreditAddReq req);

    void unlimited(Long userId, CreditUnlimitedReq req);

    PageResult<List<CreditRecordVo>> records(Long userId, CreditRecordPageQueryReq req);

    void record(
            Long userId,
            BigDecimal amount,
            String type,
            String source,
            String requestId,
            String remark);
}
