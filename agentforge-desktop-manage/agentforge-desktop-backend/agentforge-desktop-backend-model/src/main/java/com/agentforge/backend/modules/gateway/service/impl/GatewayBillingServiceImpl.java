package com.agentforge.backend.modules.gateway.service.impl;

import static com.agentforge.backend.common.platform.Values.dec;
import static com.agentforge.backend.common.platform.Values.yes;

import com.agentforge.backend.common.config.IPlatformConfig;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayCreditAccountDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayReservation;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayUsageDto;
import com.agentforge.backend.modules.gateway.service.IGatewayBillingService;
import com.agentforge.backend.modules.gateway.store.IGatewayBillingStore;
import com.agentforge.backend.modules.gateway.util.TokenUtil;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Resource;

/**
 * 计费服务：积分预扣/退款/结算 + 用量计量。
 * 一次模型调用的账务闭环为：reserve（锁户预扣）→ settle（按实际 usage 结算并落流水），
 * 失败路径由 GatewayService 调用 refund 归还预扣，保证不重不漏。
 *
 * @author changlu
 */
@Service
public class GatewayBillingServiceImpl implements IGatewayBillingService {

    @Resource
    private IGatewayBillingStore billingStore;

    @Resource
    private IPlatformConfig platformConfig;

    /** 积分兑换率兜底：配置缺失或非法时使用。 */
    private static final BigDecimal DEFAULT_TOKENS_PER_CREDIT = new BigDecimal("5200");

    /** 读取积分兑换率（多少计费 token 折算 1 积分），必须为正，否则回退兜底值。 */
    private BigDecimal tokensPerCredit() {
        BigDecimal value = platformConfig.getDecimal("platform.tokens-per-credit", DEFAULT_TOKENS_PER_CREDIT);
        return value != null && value.signum() > 0 ? value : DEFAULT_TOKENS_PER_CREDIT;
    }

    /** token → 积分：除以兑换率后乘模型倍率；免费模型恒为 0。 */
    @Override
    public BigDecimal credits(long tokens, GatewayModelDto model) {
        if (Objects.equals(model.getFree(), 1)) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(tokens)
                .divide(tokensPerCredit(), 4, RoundingMode.HALF_UP)
                .multiply(model.getCreditMultiplier())
                .setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * 积分预扣（悲观锁防并发超扣）：
     * 免费模型或不限量账户直接放行（amount=0）；余额不足抛 QUOTA_EXHAUSTED。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public GatewayReservation reserve(long userId, BigDecimal amount, boolean free) {
        GatewayCreditAccountDto creditAccount = billingStore.lockAccount(userId);
        if (creditAccount == null) {
            throw PlatformException.bad("积分账户不存在");
        }
        boolean skip = free || Objects.equals(creditAccount.getUnlimited(), 1);
        if (!skip && creditAccount.getCreditsBalance().compareTo(amount) < 0) {
            throw new PlatformException(409, "QUOTA_EXHAUSTED", "账号积分不足");
        }
        BigDecimal reserved = skip ? BigDecimal.ZERO : amount;
        if (reserved.signum() > 0) {
            billingStore.changeBalance(userId, reserved.negate());
        }
        return new GatewayReservation(userId, reserved, skip);
    }

    /** 退款：仅在预扣金额 > 0 时回补余额（免费/不限量调用无需退款）。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void refund(GatewayReservation reservation) {
        if (reservation.amount.signum() > 0) {
            billingStore.lockAccount(reservation.userId);
            billingStore.changeBalance(reservation.userId, reservation.amount);
        }
    }

    /**
     * 结算：按实际用量扣费并落用量流水。
     * - 以 requestId 幂等：重复结算直接返回 false（并发场景由唯一约束兜底）；
     * - 实扣为实际用量折算的积分，余额回补预扣与实扣的差额；
     * - 免计费（uncharged）时实扣为 0，仅记录流水。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean settle(GatewayReservation reservation, GatewayUsageDto log) {
        billingStore.lockAccount(reservation.userId);
        if (billingStore.usageExists(log.getRequestId())) {
            return false;
        }
        BigDecimal actual = reservation.uncharged ? BigDecimal.ZERO : log.getCredits();
        log.setCreditsCharged(actual);
        billingStore.saveUsage(log);
        billingStore.record(
                reservation.userId,
                actual.negate(),
                "CONSUME",
                "USAGE",
                log.getRequestId(),
                "模型调用");
        billingStore.changeBalance(reservation.userId, reservation.amount.subtract(actual));
        return true;
    }

    @Override
    public void recordFailure(GatewayUsageDto usage) {
        if (usage == null || usage.getRequestId() == null) {
            return;
        }
        if (billingStore.usageExists(usage.getRequestId())) {
            return;
        }
        billingStore.saveUsage(usage);
    }

    /**
     * 按原始 usage 归一化 token 口径并计算积分/成本。
     * 返回待结算的内部用量记录，交给网关补齐请求上下文后入库，不直接用于接口响应。
     *
     * @param raw 上游返回的 usage 结构（OpenAI / Anthropic 字段均可，token 数值提取统一走
     *            {@link TokenUtil#number}）
     * @param estimatedInput 上游缺 usage 时的输入估算
     * @param estimatedOutput 上游缺 usage 时的输出估算
     */
    @Override
    public GatewayUsageDto metering(
            GatewayModelDto model, Map<String, Object> raw, int estimatedInput, int estimatedOutput) {
        // 口径判定：prompt/input 与 completion/output 任一侧缺失即视为"估算"，整体作废原始 usage
        boolean estimated =
                raw == null
                        || (!(raw.get("prompt_tokens") instanceof Number)
                                && !(raw.get("input_tokens") instanceof Number))
                        || (!(raw.get("completion_tokens") instanceof Number)
                                && !(raw.get("output_tokens") instanceof Number));
        Map<String, Object> usageValues = estimated ? Collections.<String, Object>emptyMap() : raw;
        long input = estimated ? estimatedInput : TokenUtil.number(usageValues, "prompt_tokens", "input_tokens");
        long output =
                estimated ? estimatedOutput : TokenUtil.number(usageValues, "completion_tokens", "output_tokens");
        // 缓存命中字段：OpenAI（prompt_cache_hit_tokens / prompt_tokens_details）与 Anthropic（cache_read）
        long cached = TokenUtil.number(usageValues, "prompt_cache_hit_tokens", "cache_read_input_tokens");
        long creation = TokenUtil.number(usageValues, "cache_creation_input_tokens");
        if (usageValues.get("prompt_tokens_details") instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> tokenDetails = (Map<String, Object>) usageValues.get("prompt_tokens_details");
            cached = TokenUtil.number(tokenDetails, "cached_tokens");
        }
        long reasoning = 0;
        if (usageValues.get("completion_tokens_details") instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> tokenDetails = (Map<String, Object>) usageValues.get("completion_tokens_details");
            reasoning = TokenUtil.number(tokenDetails, "reasoning_tokens");
        }
        // Anthropic 口径：input_tokens 不含缓存部分，需补加命中与新建缓存
        if (usageValues.containsKey("cache_read_input_tokens")
                || usageValues.containsKey("cache_creation_input_tokens")) {
            input += cached + creation;
        }
        cached = Math.min(Math.max(0, cached), input); // 缓存命中不可超过总输入
        // 计费 token：非缓存输入按原价，缓存命中按 cacheRatio 折算；免费模型计 0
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
        // 成本按千 token 单价折算：输入/缓存命中/缓存新建/输出四段分别计价后求和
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
        GatewayUsageDto result = new GatewayUsageDto();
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
}
