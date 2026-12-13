package com.agentforge.backend.modules.config.service;

import com.agentforge.backend.modules.config.domain.req.SystemConfigUpdateReq;
import com.agentforge.backend.modules.config.domain.vo.SystemConfigVo;

import java.util.List;

public interface ISystemConfigService {
    /** 查询全部配置，供后台渲染。 */
    List<SystemConfigVo> list();

    /** 校验类型 + 写库 + 刷新缓存。 */
    void update(SystemConfigUpdateReq req);
}
