package com.agentforge.backend.modules.channel.service;
import static com.agentforge.backend.common.platform.BusinessSupport.*;
import com.agentforge.backend.common.platform.*;import com.agentforge.backend.domain.common.pager.*;
import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;
import java.util.*;import java.math.*;
import com.agentforge.backend.modules.channel.domain.req.*;import com.agentforge.backend.modules.channel.domain.vo.*;import com.agentforge.backend.modules.channel.domain.pojo.*;import com.agentforge.backend.modules.channel.domain.dto.*;import com.agentforge.backend.modules.channel.dao.*;import com.agentforge.backend.modules.model.dao.ModelDao;import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;public interface IChannelModelService {PageResult<List<ChannelModelVo>> page(ChannelModelPageQueryReq req);ChannelModelVo save(ChannelModelUpsertReq req);void delete(Long id);ChannelModelPojo get(Long id);}