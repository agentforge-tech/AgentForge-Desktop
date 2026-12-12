package com.agentforge.backend.modules.usage.service;
import static com.agentforge.backend.common.platform.BusinessSupport.*;
import com.agentforge.backend.common.platform.*;import com.agentforge.backend.domain.common.pager.*;
import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;
import java.util.*;import java.math.*;
import com.agentforge.backend.modules.usage.domain.req.*;import com.agentforge.backend.modules.usage.domain.vo.*;import com.agentforge.backend.modules.usage.domain.pojo.*;import com.agentforge.backend.modules.usage.domain.dto.*;import com.agentforge.backend.modules.usage.dao.*;public interface IUsageService {PageResult<List<UsageVo>> page(UsageQueryReq req);void exportCsv(UsageQueryReq req,java.io.Writer writer)throws java.io.IOException;UsageQueryDto query(UsageQueryReq req);}