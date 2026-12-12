package com.agentforge.backend.modules.user.dao;

import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.modules.user.domain.dto.UserPageQueryDto;
import com.agentforge.backend.modules.user.domain.pojo.UserPojo;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface UserDao {
    int insert(UserPojo pojo);

    int updateById(UserPojo pojo);

    UserPojo selectById(@Param("id") Long id);

    int deleteById(@Param("id") Long id);

    Integer getPageCount(@Param("model") UserPageQueryDto model);

    List<UserPojo> selectPageList(PageQuery<UserPageQueryDto> query);

    UserPojo selectByUsername(@Param("username") String username);

    int resetPassword(@Param("id") Long id, @Param("hash") String hash);

    int initializePassword(@Param("id") Long id, @Param("previousHash") String previousHash,
            @Param("hash") String hash);
}
