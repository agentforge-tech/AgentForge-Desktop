package com.agentforge.backend.modules.auth.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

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
import java.util.Objects;

@Service
public class AuthServiceImpl implements IAuthService {

    private final UserDao users;
    private final ApiKeyDao keys;
    private final IUserService service;
    private final Secrets secrets;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    public AuthServiceImpl(UserDao users, ApiKeyDao keys, IUserService service, Secrets secrets) {
        this.users = users;
        this.keys = keys;
        this.service = service;
        this.secrets = secrets;
    }

    private String bearer(String auth) {
        if (auth == null || !auth.startsWith("Bearer ") || auth.length() < 8) {
            throw new PlatformException(401, "UNAUTHORIZED", "请提供有效凭证");
        }
        return auth.substring(7);
    }

    public LoginVo login(LoginReq req, boolean admin) {
        required(req.getUsername(), "账号不能为空");
        required(req.getPassword(), "密码不能为空");
        UserPojo p = users.selectByUsername(req.getUsername());
        if (p == null || !passwords.matches(req.getPassword(), p.getPasswordHash())) {
            throw new PlatformException(401, "UNAUTHORIZED", "账号或密码错误");
        }
        service.active(p.getId());
        if (admin && !"ADMIN".equals(p.getRole())) {
            throw new PlatformException(403, "FORBIDDEN", "需要管理员权限");
        }
        LoginVo vo = new LoginVo();
        vo.setToken(secrets.token(p.getId(), p.getTokenVersion()));
        vo.setExpiresIn(86400);
        vo.setUser(service.profile(p));
        return vo;
    }

    public UserPojo authenticate(String auth, boolean admin) {
        Map<String, Object> claims = secrets.verify(bearer(auth));
        UserPojo p = service.active(Long.parseLong(String.valueOf(claims.get("sub"))));
        if (!Objects.equals(p.getTokenVersion(), ((Number) claims.get("ver")).intValue())) {
            throw new PlatformException(401, "UNAUTHORIZED", "登录已失效");
        }
        if (admin && !"ADMIN".equals(p.getRole())) {
            throw new PlatformException(403, "FORBIDDEN", "需要管理员权限");
        }
        return p;
    }

    public Long keyUser(String auth) {
        ApiKeyPojo k = keys.selectByHash(Secrets.hash(bearer(auth)));
        if (k == null || !"ACTIVE".equals(k.getStatus())) {
            throw new PlatformException(401, "UNAUTHORIZED", "API Key 无效");
        }
        service.active(k.getUserId());
        k.setLastUsedAt(new Date());
        keys.updateById(k);
        return k.getUserId();
    }

    public UserVo profile(UserPojo p) {
        return service.profile(p);
    }
}
