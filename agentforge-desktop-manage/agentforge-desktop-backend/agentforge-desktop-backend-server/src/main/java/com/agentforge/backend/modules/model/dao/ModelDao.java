package com.agentforge.backend.modules.model.dao;

import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.modules.model.domain.dto.ModelPageQueryDto;
import com.agentforge.backend.modules.model.domain.dto.ModelDetailDto;
import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ModelDao {
    int insert(ModelPojo pojo);

    int updateById(ModelPojo pojo);

    ModelPojo selectById(@Param("id") Long id);

    int deleteById(@Param("id") Long id);

    Integer getPageCount(@Param("model") ModelPageQueryDto model);

    List<ModelDetailDto> selectPageList(PageQuery<ModelPageQueryDto> query);

    ModelPojo selectByCode(@Param("code") String code);

    List<ModelPojo> selectAvailable();
}
