package com.agentforge.backend.modules.credit.dao;
import com.agentforge.backend.modules.credit.domain.pojo.UserCreditPojo;import org.apache.ibatis.annotations.Param;import java.util.List;import java.math.BigDecimal;import com.agentforge.backend.domain.common.pager.PageQuery;
public interface UserCreditDao {
int insert(UserCreditPojo pojo);int updateById(UserCreditPojo pojo);UserCreditPojo selectById(@Param("id") Long id); int deleteById(@Param("id") Long id);UserCreditPojo lockByUserId(@Param("userId") Long userId); UserCreditPojo selectByUserId(@Param("userId") Long userId); int changeBalance(@Param("userId") Long userId,@Param("delta") BigDecimal delta);
}