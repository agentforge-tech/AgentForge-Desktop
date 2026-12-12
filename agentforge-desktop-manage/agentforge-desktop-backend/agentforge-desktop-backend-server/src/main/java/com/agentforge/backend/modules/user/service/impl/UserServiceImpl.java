package com.agentforge.backend.modules.user.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;
import static com.agentforge.backend.common.platform.BusinessSupport.copyNonNull;
import static com.agentforge.backend.common.platform.BusinessSupport.nonNegative;
import static com.agentforge.backend.common.platform.BusinessSupport.required;
import static com.agentforge.backend.common.platform.BusinessSupport.state;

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

import javax.annotation.Resource;

/** 用户账号管理：账号、积分账户和用户 Key 在创建事务内一并初始化。 */
@Service
public class UserServiceImpl implements IUserService {

    @Resource
    private UserDao userDao;

    @Resource
    private UserCreditDao userCreditDao;

    @Resource
    private ICreditService creditService;

    @Resource
    private IApiKeyService apiKeyService;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    /** 查询用户展示信息及积分余额，不返回密码哈希。 */
    @Override
    public UserVo get(Long id) {
        return profile(copy(requireUser(id), UserVo.class));
    }

    /** 实体仅用于内部账号维护，不通过 Service 查询接口返回。 */
    private UserPojo requireUser(Long id) {
        UserPojo user = userDao.selectById(id);
        if (user == null || Objects.equals(user.getIsDeleted(), 1)) {
            throw PlatformException.bad("账号不存在");
        }
        return user;
    }

    /** 校验账号存在且启用；返回身份视图，不额外读取积分账户。 */
    @Override
    public UserVo active(Long id) {
        UserPojo user = userDao.selectById(id);
        if (user == null || Objects.equals(user.getIsDeleted(), 1) || !"ACTIVE".equals(user.getStatus())) {
            throw new PlatformException(403, "USER_DISABLED", "账号已禁用");
        }
        return copy(user, UserVo.class);
    }

    /** BCrypt 仅接受不超过 72 字节的密码，按 UTF-8 校验实际长度。 */
    private void validatePassword(String password) {
        if (password == null || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw PlatformException.bad("密码至少 8 字符且不超过 72 字节");
        }
    }

    /** 为用户视图附加积分账户信息，不向调用方暴露密码哈希。 */
    @Override
    public UserVo profile(UserVo user) {
        UserVo vo = copy(user, UserVo.class);
        CreditVo credit = creditService.account(user.getId());
        vo.setCreditsBalance(credit.getCreditsBalance());
        vo.setUnlimited(credit.getUnlimited());
        return vo;
    }

    /** 分页查询用户并组装管理端展示信息。 */
    @Override
    public PageResult<List<UserVo>> page(UserPageQueryReq req) {
        UserPageQueryDto filter = copy(req, UserPageQueryDto.class);
        PageQuery<UserPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), filter);
        List<UserVo> result = new ArrayList<UserVo>();
        int count = userDao.getPageCount(filter);
        if (count > 0) {
            for (UserPojo user : userDao.selectPageList(query)) {
                result.add(profile(copy(user, UserVo.class)));
            }
        }
        return new PageResult<List<UserVo>>(result, count, query);
    }

    /** 新增时初始化密码、积分和 API Key；更新时仅合并提交字段。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserSavedVo save(UserUpsertReq req) {
        required(req, "参数不能为空");
        boolean creating = req.getId() == null;
        if (creating) {
            required(req.getUsername(), "账号不能为空");
        } else if (req.getUsername() != null) {
            required(req.getUsername(), "账号不能为空");
        }
        state(req.getStatus(), "ACTIVE", "DISABLED");
        UserPojo user = creating ? new UserPojo() : copy(requireUser(req.getId()), UserPojo.class);
        // 管理员身份绑定账号名，禁止将系统管理员改名后失去管理入口。
        if (!creating
                && ADMIN_USERNAME.equals(user.getUsername())
                && req.getUsername() != null
                && !ADMIN_USERNAME.equals(req.getUsername())) {
            throw PlatformException.bad("系统管理员账号不能修改");
        }
        copyNonNull(req, user);
        UserSavedVo result = new UserSavedVo();
        if (creating) {
            validatePassword(req.getPassword());
            user.setPasswordHash(passwords.encode(req.getPassword()));
            userDao.insert(user);
            BigDecimal initialCredits =
                    req.getInitialCredits() == null
                            ? BigDecimal.ZERO
                            : req.getInitialCredits().setScale(4, RoundingMode.HALF_UP);
            nonNegative(initialCredits);
            UserCreditPojo creditAccount = new UserCreditPojo();
            creditAccount.setUserId(user.getId());
            creditAccount.setCreditsBalance(initialCredits);
            creditAccount.setUnlimited(req.getUnlimited() == null ? 0 : req.getUnlimited());
            userCreditDao.insert(creditAccount);
            if (initialCredits.signum() > 0) {
                creditService.record(user.getId(), initialCredits, "ADD", "BASE", null, "初始积分");
            }
            result.setApiKey(apiKeyService.reset(user.getId()).getApiKey());
        } else {
            userDao.updateById(user);
        }
        result.setId(user.getId());
        return result;
    }

    /** 禁止删除当前管理员，再对目标账号执行软删除。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, Long operatorId) {
        if (Objects.equals(id, operatorId)) {
            throw PlatformException.bad("不能删除当前管理员");
        }
        requireUser(id);
        userDao.deleteById(id);
    }

    /** 重置密码；当前不维护 Token 版本，已有登录 Token 持续有效至过期。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Long id, ResetPasswordReq req) {
        requireUser(id);
        validatePassword(req.getPassword());
        userDao.resetPassword(id, passwords.encode(req.getPassword()));
    }

    /** 使用启动配置初始化 admin，保留已设置的密码。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void bootstrap(String password) {
        if (password == null || password.trim().isEmpty()) {
            return;
        }
        UserPojo admin = userDao.selectByUsername(ADMIN_USERNAME);
        if (admin != null) {
            if (PASSWORD_UNINITIALIZED.equals(admin.getPasswordHash())) {
                validatePassword(password);
                if (userDao.initializePassword(admin.getId(), PASSWORD_UNINITIALIZED,
                        passwords.encode(password)) > 0) {
                    apiKeyService.reset(admin.getId());
                }
            }
            return;
        }
        UserUpsertReq req = new UserUpsertReq();
        req.setUsername(ADMIN_USERNAME);
        req.setDisplayName("管理员");
        req.setPassword(password);
        save(req);
    }
}
