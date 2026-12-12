package com.agentforge.backend.modules.usage.service;

import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.usage.domain.dto.UsageQueryDto;
import com.agentforge.backend.modules.usage.domain.req.UsageQueryReq;
import com.agentforge.backend.modules.usage.domain.vo.UsageVo;

import java.util.List;

/** 用量查询与导出接口，统一时间和模型筛选口径。 */
public interface IUsageService {
    /** 分页返回用量明细视图。 */
    PageResult<List<UsageVo>> page(UsageQueryReq req);

    /** 分批导出 CSV，转义引号并防止单元格公式注入；不关闭调用方的 Writer。 */
    void exportCsv(UsageQueryReq req, java.io.Writer writer) throws java.io.IOException;

    /** 将请求转换为内部查询 DTO，供用量与看板查询共享筛选条件。 */
    UsageQueryDto query(UsageQueryReq req);
}
