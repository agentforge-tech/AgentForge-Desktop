package com.agentforge.backend.modules.credit.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.credit.dao.CreditRecordDao;
import com.agentforge.backend.modules.credit.dao.UserCreditDao;
import com.agentforge.backend.modules.credit.domain.dto.CreditRecordPageQueryDto;
import com.agentforge.backend.modules.credit.domain.pojo.CreditRecordPojo;
import com.agentforge.backend.modules.credit.domain.pojo.UserCreditPojo;
import com.agentforge.backend.modules.credit.domain.req.CreditAddReq;
import com.agentforge.backend.modules.credit.domain.req.CreditRecordPageQueryReq;
import com.agentforge.backend.modules.credit.domain.req.CreditUnlimitedReq;
import com.agentforge.backend.modules.credit.domain.vo.CreditRecordVo;
import com.agentforge.backend.modules.credit.domain.vo.CreditVo;
import com.agentforge.backend.modules.credit.service.ICreditService;
import com.agentforge.backend.modules.usage.dao.UsageLogDao;
import com.agentforge.backend.modules.user.dao.UserDao;
import com.agentforge.backend.modules.user.domain.pojo.UserPojo;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

@Service
public class CreditServiceImpl implements ICreditService {

    private static final List<String> SOURCES =
            Arrays.asList(
                    "BASE", "DAILY_FREE", "ACTIVITY", "PROMO", "COMPENSATE", "ADMIN", "RECHARGE");

    private final UserCreditDao accounts;
    private final CreditRecordDao records;
    private final UserDao users;
    private final UsageLogDao usage;

    public CreditServiceImpl(
            UserCreditDao accounts, CreditRecordDao records, UserDao users, UsageLogDao usage) {
        this.accounts = accounts;
        this.records = records;
        this.users = users;
        this.usage = usage;
    }

    private void requireUser(Long id) {
        UserPojo u = users.selectById(id);
        if (u == null || Objects.equals(u.getIsDeleted(), 1)) {
            throw PlatformException.bad("用户不存在");
        }
    }

    public CreditVo account(Long id) {
        UserCreditPojo p = accounts.selectByUserId(id);
        if (p == null) {
            throw PlatformException.bad("积分账户不存在");
        }
        CreditVo vo = new CreditVo();
        vo.setCreditsBalance(p.getCreditsBalance());
        vo.setUnlimited(Objects.equals(p.getUnlimited(), 1));
        vo.setExhausted(!vo.getUnlimited() && p.getCreditsBalance().signum() <= 0);
        vo.setTokensUsed(usage.sumTokensByUserId(id));
        return vo;
    }

    @Transactional(rollbackFor = Exception.class)
    public void add(Long id, CreditAddReq req) {
        requireUser(id);
        required(req.getCredits(), "积分不能为空");
        BigDecimal amount = req.getCredits().setScale(4, RoundingMode.HALF_UP);
        if (amount.signum() <= 0 || amount.precision() > 20) {
            throw PlatformException.bad("积分必须为正数且不超过 16 位整数");
        }
        if (req.getSource() == null || !new HashSet<String>(SOURCES).contains(req.getSource())) {
            throw PlatformException.bad("积分来源无效");
        }
        accounts.lockByUserId(id);
        accounts.changeBalance(id, amount);
        record(id, amount, "ADD", req.getSource(), null, req.getRemark());
    }

    @Transactional(rollbackFor = Exception.class)
    public void unlimited(Long id, CreditUnlimitedReq req) {
        requireUser(id);
        required(req.getUnlimited(), "请指定积分模式");
        UserCreditPojo p = accounts.lockByUserId(id);
        p.setUnlimited(req.getUnlimited() ? 1 : 0);
        accounts.updateById(p);
    }

    public void record(
            Long id,
            BigDecimal amount,
            String type,
            String source,
            String requestId,
            String remark) {
        CreditRecordPojo p = new CreditRecordPojo();
        p.setUserId(id);
        p.setChangeCredits(amount);
        p.setType(type);
        p.setSource(source);
        p.setRequestId(requestId);
        p.setRemark(remark == null ? "" : remark);
        records.insert(p);
    }

    public PageResult<List<CreditRecordVo>> records(Long id, CreditRecordPageQueryReq req) {
        requireUser(id);
        CreditRecordPageQueryDto model = copy(req, CreditRecordPageQueryDto.class);
        model.setUserId(id);
        PageQuery<CreditRecordPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), model);
        List<CreditRecordVo> result = new ArrayList<CreditRecordVo>();
        int count = records.getPageCount(model);
        if (count > 0) {
            for (CreditRecordPojo p : records.selectPageList(query)) {
                result.add(copy(p, CreditRecordVo.class));
            }
        }
        return new PageResult<List<CreditRecordVo>>(result, count, query);
    }
}
