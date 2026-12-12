package com.agentforge.backend.modules.user.service;

import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.user.domain.req.ResetPasswordReq;
import com.agentforge.backend.modules.user.domain.req.UserPageQueryReq;
import com.agentforge.backend.modules.user.domain.req.UserUpsertReq;
import com.agentforge.backend.modules.user.domain.vo.UserSavedVo;
import com.agentforge.backend.modules.user.domain.vo.UserVo;

import java.util.List;

/** 用户账号管理接口，对外返回脱敏视图。 */
public interface IUserService {
    /** 初期固定使用 admin 作为唯一系统管理员账号。 */
    String ADMIN_USERNAME = "admin";
    String PASSWORD_UNINITIALIZED = "!INIT_PASSWORD!";

    /** 创建或部分更新用户；新用户一并初始化积分账户与 API Key。 */
    UserSavedVo save(UserUpsertReq req);

    /** 查询用户信息及积分余额。 */
    UserVo get(Long id);

    /** 校验账号存在且启用，返回不含密码哈希的身份视图，不额外查询积分。 */
    UserVo active(Long id);

    /** 分页查询用户。 */
    PageResult<List<UserVo>> page(UserPageQueryReq req);

    /** 软删除用户，禁止删除当前管理员。 */
    void delete(Long id, Long operatorId);

    /** 重置密码，已有 JWT 保持有效至过期。 */
    void resetPassword(Long id, ResetPasswordReq req);

    /** 使用配置密码初始化固定管理员 admin，保留已设置的密码。 */
    void bootstrap(String password);

    /** 为用户身份视图附加积分账户信息。 */
    UserVo profile(UserVo user);
}
