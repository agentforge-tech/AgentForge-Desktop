package com.agentforge.backend.modules.config.dao;

import com.agentforge.backend.modules.config.domain.pojo.SystemConfigPojo;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface SystemConfigDao {
    int insert(SystemConfigPojo pojo);

    int updateById(SystemConfigPojo pojo);

    SystemConfigPojo selectByKey(@Param("configKey") String configKey);

    List<SystemConfigPojo> selectAll();
}
