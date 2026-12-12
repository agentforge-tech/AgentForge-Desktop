package com.agentforge.backend.modules.auth.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;
import static com.agentforge.backend.common.platform.BusinessSupport.required;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.common.platform.Secrets;
import com.agentforge.backend.modules.apikey.dao.ApiKeyDao;
import com.agentforge.backend.modules.apikey.domain.pojo.ApiKeyPojo;
import com.agentforge.backend.modules.auth.domain.req.LoginReq;
import com.agentforge.backend.modules.auth.domain.vo.LoginVo;
import com.agentforge.backend.modules.auth.service.IAuthService;
import com.agentforge.backend.modules.user.dao.UserDao;
import com.agentforge.backend.modules.user.domain.pojo.UserPojo;
import com.agentforge.backend.modules.user.domain.vo.UserVo;
import com.agentforge.backend.modules.user.service.IUserService;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.Map;

import javax.annotation.Resource;

/** 认证实现：统一处理登录签发、JWT 会话校验和网关 API Key 鉴权。 */
@Service
public class AuthServiceImpl implements IAuthService {

    @Resource
    private UserDao userDao;

    @Resource
    private ApiKeyDao apiKeyDao;

    @Resource
    private IUserService userService;

    @Resource
    private Secrets secrets;

    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    /** 提取 Bearer 凭据；这里只检查请求头格式，实际凭据由 JWT 或 API Key 流程分别验证。 */
    private String bearer(String auth) {
        if (auth == null || !auth.startsWith("Bearer ") || auth.length() < 8) {
            throw new PlatformException(401, "UNAUTHORIZED", "请提供有效凭证");
        }
        return auth.substring(7);
    }

    /** 校验密码及账号权限，签发登录 JWT。 */
    @Override
    public LoginVo login(LoginReq req, boolean admin) {
        required(req.getUsername(), "账号不能为空");
        required(req.getPassword(), "密码不能为空");
        UserPojo p = userDao.selectByUsername(req.getUsername());
        if (p == null
                || IUserService.PASSWORD_UNINITIALIZED.equals(p.getPasswordHash())
                || !passwords.matches(req.getPassword(), p.getPasswordHash())) {
            throw new PlatformException(401, "UNAUTHORIZED", "账号或密码错误");
        }
        // 每次登录检查账号状态；管理员入口仅允许固定账号 admin。
        userService.active(p.getId());
        if (admin && !IUserService.ADMIN_USERNAME.equals(p.getUsername())) {
            throw new PlatformException(403, "FORBIDDEN", "需要管理员权限");
        }
        LoginVo vo = new LoginVo();
        vo.setToken(secrets.token(p.getId()));
        vo.setExpiresIn(86400);
        vo.setUser(userService.profile(copy(p, UserVo.class)));
        return vo;
    }

    /** JWT 验签后回查账号，保证禁用或删除账号后可即时拒绝访问。 */
    @Override
    public UserVo authenticate(String auth, boolean admin) {
        Map<String, Object> claims = secrets.verify(bearer(auth));
        UserVo user = userService.active(Long.parseLong(String.valueOf(claims.get("sub"))));
        if (admin && !IUserService.ADMIN_USERNAME.equals(user.getUsername())) {
            throw new PlatformException(403, "FORBIDDEN", "需要管理员权限");
        }
        return userService.profile(user);
    }

    /** 网关凭用户 Key 定位账号；此处仅鉴权，积分预扣与结算由网关计费流程负责。 */
    @Override
    public Long keyUser(String auth) {
        // 用户 Key 无需解密：对请求中的明文计算哈希，再与数据库记录匹配。
        ApiKeyPojo k = apiKeyDao.selectByHash(Secrets.hash(bearer(auth)));
        if (k == null || !"ACTIVE".equals(k.getStatus())) {
            throw new PlatformException(401, "UNAUTHORIZED", "API Key 无效");
        }
        userService.active(k.getUserId());
        k.setLastUsedAt(new Date());
        apiKeyDao.updateById(k);
        return k.getUserId();
    }

    /** 复用用户服务的脱敏投影，保持登录响应与当前用户查询的字段一致。 */
    @Override
    public UserVo profile(UserVo user) {
        return userService.profile(user);
    }
}
