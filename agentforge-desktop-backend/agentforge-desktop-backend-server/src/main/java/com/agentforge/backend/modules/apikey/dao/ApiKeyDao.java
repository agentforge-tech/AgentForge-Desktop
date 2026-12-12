package com.agentforge.backend.modules.apikey.dao;
import com.agentforge.backend.modules.apikey.domain.pojo.ApiKeyPojo;import org.apache.ibatis.annotations.Param;import java.util.List;import java.math.BigDecimal;import com.agentforge.backend.domain.common.pager.PageQuery;
public interface ApiKeyDao {
int insert(ApiKeyPojo pojo);int updateById(ApiKeyPojo pojo);ApiKeyPojo selectById(@Param("id") Long id); int deleteById(@Param("id") Long id);ApiKeyPojo selectByUserId(@Param("userId") Long userId); ApiKeyPojo selectByHash(@Param("hash") String hash);
}