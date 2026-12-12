package com.agentforge.backend.modules.group.service;
import static com.agentforge.backend.common.platform.BusinessSupport.*;
import com.agentforge.backend.common.platform.*;import com.agentforge.backend.domain.common.pager.*;
import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;
import java.util.*;import java.math.*;
import com.agentforge.backend.modules.group.domain.req.*;import com.agentforge.backend.modules.group.domain.vo.*;import com.agentforge.backend.modules.group.domain.pojo.*;import com.agentforge.backend.modules.group.domain.dto.*;import com.agentforge.backend.modules.group.dao.*;public interface IGroupService {PageResult<List<GroupVo>> page(GroupPageQueryReq req);GroupVo save(GroupUpsertReq req);void delete(Long id);GroupPojo get(Long id);}