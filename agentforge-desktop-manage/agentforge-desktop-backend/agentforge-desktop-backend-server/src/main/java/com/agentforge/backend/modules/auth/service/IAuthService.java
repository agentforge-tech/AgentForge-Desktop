package com.agentforge.backend.modules.auth.service;

import com.agentforge.backend.modules.auth.domain.req.LoginReq;
import com.agentforge.backend.modules.auth.domain.vo.LoginVo;
import com.agentforge.backend.modules.user.domain.vo.UserVo;

/** 认证服务：控制面使用登录 JWT，模型网关使用用户 API Key，两类凭据分别校验。 */
public interface IAuthService {
    /**
     * 校验账号密码、账号状态及入口权限，签发有效期为一天的登录 Token。
     *
     * @param req 登录账号与密码
     * @param admin 是否仅允许系统管理员账号 admin
     */
    LoginVo login(LoginReq req, boolean admin);

    /**
     * 校验登录 JWT 和账号状态，返回当前用户的脱敏视图。
     *
     * @param authorization Authorization 请求头，格式为 Bearer 加登录 JWT
     * @param admin 是否仅允许系统管理员账号 admin
     */
    UserVo authenticate(String authorization, boolean admin);

    /** 校验 Bearer 用户 API Key 及账号状态，更新 Key 最近使用时间，返回计费用户 ID。 */
    Long keyUser(String authorization);

    /** 为用户身份视图附加积分信息，不返回密码哈希等内部字段。 */
    UserVo profile(UserVo user);
}
