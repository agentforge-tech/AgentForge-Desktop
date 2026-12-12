package com.agentforge.backend.modules.usage.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.usage.dao.UsageLogDao;
import com.agentforge.backend.modules.usage.domain.dto.UsageDetailDto;
import com.agentforge.backend.modules.usage.domain.dto.UsageQueryDto;
import com.agentforge.backend.modules.usage.domain.req.UsageQueryReq;
import com.agentforge.backend.modules.usage.domain.vo.UsageVo;
import com.agentforge.backend.modules.usage.service.IUsageService;

import org.springframework.beans.BeanWrapperImpl;
import org.springframework.stereotype.Service;

import java.io.Writer;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.annotation.Resource;

/** 用量查询与导出：统一筛选口径，按批次输出 CSV，避免一次加载全部明细。 */
@Service
public class UsageServiceImpl implements IUsageService {

    @Resource
    private UsageLogDao usageLogDao;

    /** 转换筛选条件；时间范围为左闭右开，结束时间必须晚于开始时间。 */
    @Override
    public UsageQueryDto query(UsageQueryReq req) {
        UsageQueryDto queryDto = copy(req, UsageQueryDto.class);
        if (req.getModelCode() != null && !req.getModelCode().trim().isEmpty()) {
            queryDto.setModelCodes(Arrays.asList(req.getModelCode().split(",")));
        }
        LocalDateTime start = null;
        LocalDateTime end = null;
        try {
            if (req.getStart() != null && !req.getStart().trim().isEmpty()) {
                start = LocalDateTime.parse(req.getStart().replace(' ', 'T'));
                queryDto.setStart(start.toString().replace('T', ' '));
            }
            if (req.getEnd() != null && !req.getEnd().trim().isEmpty()) {
                end = LocalDateTime.parse(req.getEnd().replace(' ', 'T'));
                queryDto.setEnd(end.toString().replace('T', ' '));
            }
        } catch (Exception e) {
            throw PlatformException.bad("时间格式无效");
        }
        if (start != null && end != null && !start.isBefore(end)) {
            throw PlatformException.bad("结束时间必须晚于开始时间");
        }
        return queryDto;
    }

    /** 按相同筛选条件查询分页明细并转换为视图。 */
    @Override
    public PageResult<List<UsageVo>> page(UsageQueryReq req) {
        UsageQueryDto filter = query(req);
        PageQuery<UsageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), filter);
        int count = usageLogDao.getPageCount(filter);
        List<UsageVo> result = new ArrayList<UsageVo>();
        if (count > 0) {
            for (UsageDetailDto usageDetail : usageLogDao.selectPageList(query)) {
                result.add(copy(usageDetail, UsageVo.class));
            }
        }
        return new PageResult<List<UsageVo>>(result, count, query);
    }

    /** 每批导出 500 条明细；写入 UTF-8 BOM，并转义引号和潜在公式前缀。 */
    @Override
    public void exportCsv(UsageQueryReq req, Writer writer) throws java.io.IOException {
        String[] columns = {
            "requestId",
            "createTime",
            "username",
            "modelCode",
            "channelName",
            "inputTokens",
            "cachedTokens",
            "cacheCreationTokens",
            "outputTokens",
            "reasoningTokens",
            "totalTokens",
            "billedTokens",
            "creditsCharged",
            "credits",
            "cost",
            "estimated",
            "status"
        };
        writer.write('\ufeff');
        writer.write(String.join(",", columns) + "\r\n");
        UsageQueryDto model = query(req);
        PageQuery<UsageQueryDto> query = new PageQuery<UsageQueryDto>(1, 500);
        query.setModel(model);
        while (true) {
            List<UsageDetailDto> rows = usageLogDao.selectPageList(query);
            for (UsageDetailDto row : rows) {
                BeanWrapperImpl bean = new BeanWrapperImpl(row);
                List<String> cells = new ArrayList<String>();
                for (String column : columns) {
                    Object value = bean.getPropertyValue(column);
                    String cell;
                    if (value instanceof java.util.Date) {
                        cell =
                                new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                                        .format((java.util.Date) value);
                    } else {
                        cell = value == null ? "" : String.valueOf(value);
                    }
                    if (cell.matches("(?s)^[\\s\\uFEFF]*[=+@\\-].*")) {
                        cell = "'" + cell;
                    }
                    cells.add("\"" + cell.replace("\"", "\"\"") + "\"");
                }
                writer.write(String.join(",", cells) + "\r\n");
            }
            writer.flush();
            if (rows.size() < 500) {
                break;
            }
            query.setPage(query.getPage() + 1);
        }
    }
}
