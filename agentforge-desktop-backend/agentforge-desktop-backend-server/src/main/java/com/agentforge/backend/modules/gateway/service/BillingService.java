package com.agentforge.backend.modules.gateway.service;

import static com.agentforge.backend.common.platform.Values.*;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.modules.credit.dao.UserCreditDao;
import com.agentforge.backend.modules.credit.domain.pojo.UserCreditPojo;
import com.agentforge.backend.modules.credit.service.ICreditService;
import com.agentforge.backend.modules.usage.dao.UsageLogDao;
import com.agentforge.backend.modules.usage.domain.pojo.UsageLogPojo;
import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;

@Service
public class BillingService {

    private final UserCreditDao accounts;
    private final UsageLogDao usage;
    private final ICreditService credits;
    private final BigDecimal tokensPerCredit;

    public BillingService(
            UserCreditDao a,
            UsageLogDao u,
            ICreditService c,
            @Value("${platform.tokens-per-credit:5200}") BigDecimal rate) {
        if (rate.signum() <= 0) {
            throw new IllegalArgumentException("tokens-per-credit must be positive");
        }
        accounts = a;
        usage = u;
        credits = c;
        tokensPerCredit = rate;
    }

    public BigDecimal credits(long tokens, ModelPojo model) {
        if (Objects.equals(model.getFree(), 1)) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(tokens)
                .divide(tokensPerCredit, 4, RoundingMode.HALF_UP)
                .multiply(model.getCreditMultiplier())
                .setScale(4, RoundingMode.HALF_UP);
    }

    /** 预扣凭据：userId + 预扣金额 + 是否免计费。 */
    public static final class Reservation {
        public final long userId;
        public final BigDecimal amount;
        public final boolean uncharged;

        public Reservation(long userId, BigDecimal amount, boolean uncharged) {
            this.userId = userId;
            this.amount = amount;
            this.uncharged = uncharged;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation reserve(long id, BigDecimal amount, boolean free) {
        UserCreditPojo c = accounts.lockByUserId(id);
        if (c == null) {
            throw PlatformException.bad("积分账户不存在");
        }
        boolean skip = free || Objects.equals(c.getUnlimited(), 1);
        if (!skip && c.getCreditsBalance().compareTo(amount) < 0) {
            throw new PlatformException(409, "QUOTA_EXHAUSTED", "账号积分不足");
        }
        BigDecimal reserved = skip ? BigDecimal.ZERO : amount;
        if (reserved.signum() > 0) {
            accounts.changeBalance(id, reserved.negate());
        }
        return new Reservation(id, reserved, skip);
    }

    @Transactional(rollbackFor = Exception.class)
    public void refund(Reservation r) {
        if (r.amount.signum() > 0) {
            accounts.lockByUserId(r.userId);
            accounts.changeBalance(r.userId, r.amount);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean settle(Reservation r, UsageLogPojo log) {
        accounts.lockByUserId(r.userId);
        if (usage.selectByRequestId(log.getRequestId()) != null) {
            return false;
        }
        BigDecimal actual = r.uncharged ? BigDecimal.ZERO : log.getCredits();
        log.setCreditsCharged(actual);
        usage.insert(log);
        credits.record(
                r.userId,
                actual.negate(),
                "CONSUME",
                "USAGE",
                log.getRequestId(),
                "模型调用");
        accounts.changeBalance(r.userId, r.amount.subtract(actual));
        return true;
    }

    /**
     * 按原始 usage 归一化 token 口径并计算积分/成本。
     *
     * @param raw 上游返回的 usage 结构（OpenAI / Anthropic 字段均可）
     * @param estimatedInput 上游缺 usage 时的输入估算
     * @param estimatedOutput 上游缺 usage 时的输出估算
     */
    public UsageLogPojo metering(
            ModelPojo model, Map<String, Object> raw, int estimatedInput, int estimatedOutput) {
        boolean estimated =
                raw == null
                        || (!(raw.get("prompt_tokens") instanceof Number)
                                && !(raw.get("input_tokens") instanceof Number))
                        || (!(raw.get("completion_tokens") instanceof Number)
                                && !(raw.get("output_tokens") instanceof Number));
        Map<String, Object> u = estimated ? Collections.<String, Object>emptyMap() : raw;
        long input = estimated ? estimatedInput : n(u, "prompt_tokens", "input_tokens");
        long output = estimated ? estimatedOutput : n(u, "completion_tokens", "output_tokens");
        long cached = n(u, "prompt_cache_hit_tokens", "cache_read_input_tokens");
        long creation = n(u, "cache_creation_input_tokens");
        if (u.get("prompt_tokens_details") instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> d = (Map<String, Object>) u.get("prompt_tokens_details");
            cached = n(d, "cached_tokens");
        }
        long reasoning = 0;
        if (u.get("completion_tokens_details") instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> d = (Map<String, Object>) u.get("completion_tokens_details");
            reasoning = n(d, "reasoning_tokens");
        }
        if (u.containsKey("cache_read_input_tokens")
                || u.containsKey("cache_creation_input_tokens")) {
            input += cached + creation;
        }
        cached = Math.min(Math.max(0, cached), input);
        long billed =
                yes(model.getFree())
                        ? 0
                        : BigDecimal.valueOf(input - cached)
                                .add(
                                        BigDecimal.valueOf(cached)
                                                .multiply(dec(model.getCacheRatio())))
                                .add(BigDecimal.valueOf(output))
                                .setScale(0, RoundingMode.HALF_UP)
                                .longValueExact();
        BigDecimal cost =
                BigDecimal.valueOf(Math.max(0, input - cached))
                        .multiply(dec(model.getInputPrice()))
                        .add(
                                BigDecimal.valueOf(cached)
                                        .multiply(dec(model.getCachedInputPrice())))
                        .add(
                                BigDecimal.valueOf(creation)
                                        .multiply(dec(model.getCacheCreationPrice())))
                        .add(BigDecimal.valueOf(output).multiply(dec(model.getOutputPrice())))
                        .divide(BigDecimal.valueOf(1000), 10, RoundingMode.HALF_UP);
        UsageLogPojo result = new UsageLogPojo();
        result.setInputTokens(Math.toIntExact(input));
        result.setCachedTokens(Math.toIntExact(cached));
        result.setCacheCreationTokens(Math.toIntExact(creation));
        result.setOutputTokens(Math.toIntExact(output));
        result.setReasoningTokens(Math.toIntExact(reasoning));
        result.setTotalTokens(Math.toIntExact(input + output));
        result.setBilledTokens(Math.toIntExact(billed));
        result.setCreditMultiplier(model.getCreditMultiplier());
        result.setCredits(credits(billed, model));
        result.setCost(cost);
        result.setEstimated(estimated ? 1 : 0);
        return result;
    }

    @SuppressWarnings("unchecked")
    private long n(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            if (m.get(k) instanceof Number) {
                Number v = (Number) m.get(k);
                return Math.max(0, v.longValue());
            }
        }
        return 0;
    }
}
