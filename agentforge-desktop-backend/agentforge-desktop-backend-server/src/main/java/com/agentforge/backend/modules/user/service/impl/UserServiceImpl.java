package com.agentforge.backend.modules.user.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.apikey.service.IApiKeyService;
import com.agentforge.backend.modules.credit.dao.UserCreditDao;
import com.agentforge.backend.modules.credit.domain.pojo.UserCreditPojo;
import com.agentforge.backend.modules.credit.domain.vo.CreditVo;
import com.agentforge.backend.modules.credit.service.ICreditService;
import com.agentforge.backend.modules.user.dao.UserDao;
import com.agentforge.backend.modules.user.domain.dto.UserPageQueryDto;
import com.agentforge.backend.modules.user.domain.pojo.UserPojo;
import com.agentforge.backend.modules.user.domain.req.ResetPasswordReq;
import com.agentforge.backend.modules.user.domain.req.UserPageQueryReq;
import com.agentforge.backend.modules.user.domain.req.UserUpsertReq;
import com.agentforge.backend.modules.user.domain.vo.UserSavedVo;
import com.agentforge.backend.modules.user.domain.vo.UserVo;
import com.agentforge.backend.modules.user.service.IUserService;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class UserServiceImpl implements IUserService {

    private final UserDao dao;
    private final UserCreditDao credits;
    private final ICreditService creditService;
    private final IApiKeyService keys;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    public UserServiceImpl(
            UserDao dao, UserCreditDao credits, ICreditService creditService, IApiKeyService keys) {
        this.dao = dao;
        this.credits = credits;
        this.creditService = creditService;
        this.keys = keys;
    }

    public UserPojo get(Long id) {
        UserPojo p = dao.selectById(id);
        if (p == null || Objects.equals(p.getIsDeleted(), 1)) {
            throw PlatformException.bad("账号不存在");
        }
        return p;
    }

    public UserPojo active(Long id) {
        UserPojo p = dao.selectById(id);
        if (p == null || Objects.equals(p.getIsDeleted(), 1) || !"ACTIVE".equals(p.getStatus())) {
            throw new PlatformException(403, "USER_DISABLED", "账号已禁用");
        }
        return p;
    }

    private void validatePassword(String p) {
        if (p == null
                || p.length() < 8
                || p.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw PlatformException.bad("密码至少 8 字符且不超过 72 字节");
        }
    }

    public UserVo profile(UserPojo p) {
        UserVo vo = copy(p, UserVo.class);
        CreditVo credit = creditService.account(p.getId());
        vo.setCreditsBalance(credit.getCreditsBalance());
        vo.setUnlimited(credit.getUnlimited());
        return vo;
    }

    public PageResult<List<UserVo>> page(UserPageQueryReq req) {
        UserPageQueryDto model = copy(req, UserPageQueryDto.class);
        PageQuery<UserPageQueryDto> query = BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), model);
        List<UserVo> result = new ArrayList<UserVo>();
        int count = dao.getPageCount(model);
        if (count > 0) {
            for (UserPojo p : dao.selectPageList(query)) {
                result.add(profile(p));
            }
        }
        return new PageResult<List<UserVo>>(result, count, query);
    }

    @Transactional(rollbackFor = Exception.class)
    public UserSavedVo save(UserUpsertReq req) {
        required(req, "参数不能为空");
        required(req.getUsername(), "账号不能为空");
        state(req.getStatus(), "ACTIVE", "DISABLED");
        boolean fresh = req.getId() == null;
        UserPojo p = fresh ? new UserPojo() : copy(get(req.getId()), UserPojo.class);
        copyNonNull(req, p);
        UserSavedVo result = new UserSavedVo();
        if (fresh) {
            validatePassword(req.getPassword());
            p.setPasswordHash(passwords.encode(req.getPassword()));
            p.setRole("USER");
            dao.insert(p);
            BigDecimal initial =
                    req.getInitialCredits() == null
                            ? BigDecimal.ZERO
                            : req.getInitialCredits().setScale(4, RoundingMode.HALF_UP);
            nonNegative(initial);
            UserCreditPojo c = new UserCreditPojo();
            c.setUserId(p.getId());
            c.setCreditsBalance(initial);
            c.setUnlimited(req.getUnlimited() == null ? 0 : req.getUnlimited());
            credits.insert(c);
            if (initial.signum() > 0) {
                creditService.record(p.getId(), initial, "ADD", "BASE", null, "初始积分");
            }
            result.setApiKey(keys.reset(p.getId()).getApiKey());
        } else {
            dao.updateById(p);
        }
        result.setId(p.getId());
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, Long operatorId) {
        if (Objects.equals(id, operatorId)) {
            throw PlatformException.bad("不能删除当前管理员");
        }
        get(id);
        dao.deleteById(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Long id, ResetPasswordReq req) {
        get(id);
        validatePassword(req.getPassword());
        dao.resetPassword(id, passwords.encode(req.getPassword()));
    }

    @Transactional(rollbackFor = Exception.class)
    public void bootstrap(String username, String password) {
        if (username == null
                || username.trim().isEmpty()
                || password == null
                || password.trim().isEmpty()
                || dao.selectByUsername(username) != null) {
            return;
        }
        UserUpsertReq req = new UserUpsertReq();
        req.setUsername(username);
        req.setDisplayName("管理员");
        req.setPassword(password);
        Long id = save(req).getId();
        UserPojo p = get(id);
        p.setRole("ADMIN");
        dao.updateById(p);
    }
}
