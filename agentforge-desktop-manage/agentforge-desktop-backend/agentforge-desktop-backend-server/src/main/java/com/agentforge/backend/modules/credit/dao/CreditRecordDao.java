package com.agentforge.backend.modules.credit.dao;

import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.modules.credit.domain.dto.CreditRecordPageQueryDto;
import com.agentforge.backend.modules.credit.domain.pojo.CreditRecordPojo;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface CreditRecordDao {
    int insert(CreditRecordPojo pojo);

    int updateById(CreditRecordPojo pojo);

    CreditRecordPojo selectById(@Param("id") Long id);

    int deleteById(@Param("id") Long id);

    Integer getPageCount(@Param("model") CreditRecordPageQueryDto model);

    List<CreditRecordPojo> selectPageList(PageQuery<CreditRecordPageQueryDto> query);

    List<CreditRecordPojo> selectByRequestId(@Param("requestId") String requestId);
}
