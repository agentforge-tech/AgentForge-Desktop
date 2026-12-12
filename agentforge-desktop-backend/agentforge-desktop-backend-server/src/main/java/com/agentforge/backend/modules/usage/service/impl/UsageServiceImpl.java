package com.agentforge.backend.modules.usage.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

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

@Service
public class UsageServiceImpl implements IUsageService {

    private final UsageLogDao dao;

    public UsageServiceImpl(UsageLogDao dao) {
        this.dao = dao;
    }

    public UsageQueryDto query(UsageQueryReq req) {
        UsageQueryDto dto = copy(req, UsageQueryDto.class);
        if (req.getModelCode() != null && !req.getModelCode().trim().isEmpty()) {
            dto.setModelCodes(Arrays.asList(req.getModelCode().split(",")));
        }
        LocalDateTime start = null, end = null;
        try {
            if (req.getStart() != null && !req.getStart().trim().isEmpty()) {
                start = LocalDateTime.parse(req.getStart().replace(' ', 'T'));
                dto.setStart(start.toString().replace('T', ' '));
            }
            if (req.getEnd() != null && !req.getEnd().trim().isEmpty()) {
                end = LocalDateTime.parse(req.getEnd().replace(' ', 'T'));
                dto.setEnd(end.toString().replace('T', ' '));
            }
        } catch (Exception e) {
            throw PlatformException.bad("时间格式无效");
        }
        if (start != null && end != null && !start.isBefore(end)) {
            throw PlatformException.bad("结束时间必须晚于开始时间");
        }
        return dto;
    }

    public PageResult<List<UsageVo>> page(UsageQueryReq req) {
        UsageQueryDto model = query(req);
        PageQuery<UsageQueryDto> query = BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), model);
        int count = dao.getPageCount(model);
        List<UsageVo> result = new ArrayList<UsageVo>();
        if (count > 0) {
            for (UsageDetailDto p : dao.selectPageList(query)) {
                result.add(copy(p, UsageVo.class));
            }
        }
        return new PageResult<List<UsageVo>>(result, count, query);
    }

    public void exportCsv(UsageQueryReq req, Writer writer) throws java.io.IOException {
        String[] columns = {
            "requestId", "createTime", "username", "modelCode", "channelName", "inputTokens",
            "cachedTokens", "cacheCreationTokens", "outputTokens", "reasoningTokens",
            "totalTokens", "billedTokens", "creditsCharged", "credits", "cost", "estimated",
            "status"
        };
        writer.write('\ufeff');
        writer.write(String.join(",", columns) + "\r\n");
        UsageQueryDto model = query(req);
        PageQuery<UsageQueryDto> query = new PageQuery<UsageQueryDto>(1, 500);
        query.setModel(model);
        while (true) {
            List<UsageDetailDto> rows = dao.selectPageList(query);
            for (UsageDetailDto row : rows) {
                BeanWrapperImpl bean = new BeanWrapperImpl(row);
                List<String> cells = new ArrayList<String>();
                for (String column : columns) {
                    Object v = bean.getPropertyValue(column);
                    String s;
                    if (v instanceof java.util.Date) {
                        s = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                                .format((java.util.Date) v);
                    } else {
                        s = v == null ? "" : String.valueOf(v);
                    }
                    if (s.matches("(?s)^[\\s\\uFEFF]*[=+@\\-].*")) {
                        s = "'" + s;
                    }
                    cells.add("\"" + s.replace("\"", "\"\"") + "\"");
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
