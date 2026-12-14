package cloud.changlu.agentforge.desktop.modules.chat.governance;

import cloud.changlu.agentforge.agent.component.governance.PermissionInterruptModule;
import cloud.changlu.agentforge.agent.component.governance.interrupt.spi.AgentInterruptStore;
import cloud.changlu.agentforge.agent.component.governance.permission.domain.PermissionDecision;
import cloud.changlu.agentforge.agent.component.governance.permission.domain.PermissionMode;
import cloud.changlu.agentforge.service.schedule.tool.domain.permission.PermissionBehavior;
import cloud.changlu.agentforge.service.schedule.tool.domain.permission.PermissionRule;

import java.util.Collection;
import java.util.Collections;

/**
 * Desktop 内置权限与 HITL 能力。
 *
 * <p>按权限模式统一装配，不再区分交互/无人值守的独立构建方法：
 *
 * <ul>
 *   <li>{@link PermissionMode#BYPASS}（完全访问、定时任务无人值守运行）：不启用 ask_user、不绑定审批规则；
 *   <li>其它模式（DEFAULT）：启用 ask_user，并对 bash 高风险命令与能力模块自带的规则发起审批。
 * </ul>
 *
 * <p>能力模块（如定时任务 agent-tool）通过 {@code CapabilityToolAssembly.permissionRules} 自带声明工具权限规则，
 * 宿主只需把这些规则透传给本类即可，无需在桌面侧硬编码工具名。
 */
public final class DesktopPermissionModule {

    private DesktopPermissionModule() {}

    public static PermissionInterruptModule build(AgentInterruptStore interruptStore) {
        return build(
                interruptStore, PermissionMode.DEFAULT, Collections.<PermissionRule>emptyList());
    }

    public static PermissionInterruptModule build(
            AgentInterruptStore interruptStore, PermissionMode permissionMode) {
        return build(interruptStore, permissionMode, Collections.<PermissionRule>emptyList());
    }

    /**
     * @param permissionMode  运行权限模式；BYPASS 表示完全放行且不启用任何人工中断（定时无人值守即用此模式）
     * @param capabilityRules 能力模块自带的工具权限规则（来自 {@code CapabilityToolAssembly}），仅非 BYPASS 时生效
     */
    public static PermissionInterruptModule build(
            AgentInterruptStore interruptStore,
            PermissionMode permissionMode,
            Collection<PermissionRule> capabilityRules) {
        if (interruptStore == null) {
            throw new IllegalArgumentException("interruptStore must not be null");
        }
        PermissionMode mode = permissionMode == null ? PermissionMode.DEFAULT : permissionMode;
        PermissionInterruptModule.Builder builder =
                PermissionInterruptModule.builder()
                        .activePermissionMode(mode)
                        .interruptStore(interruptStore);
        if (mode == PermissionMode.BYPASS) {
            // 完全访问 / 定时无人值守：无人应答，禁止 ask_user 与审批，否则会话会停在 WAITING_HITL。
            return builder.build();
        }
        builder.enableAskUser()
                .ruleHandler(new ShellCommandPermissionRuleHandler())
                .rule(
                        new ShellCommandPermissionRule(
                                "desktop_bash_high_risk", PermissionDecision.ASK));
        applyCapabilityRules(builder, capabilityRules);
        return builder.build();
    }

    /** 前端 mode 字段解析（1=默认，2=完全访问），由 {@link DesktopPermissionMode} 统一管理。 */
    public static PermissionMode resolveMode(Integer mode) {
        return DesktopPermissionMode.resolve(mode);
    }

    /** 通用适配：能力模块的 ALLOW/ASK/DENY 映射为框架 PermissionDecision。 */
    private static void applyCapabilityRules(
            PermissionInterruptModule.Builder builder, Collection<PermissionRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return;
        }
        for (PermissionRule rule : rules) {
            if (rule == null
                    || rule.getToolName() == null
                    || rule.getToolName().trim().isEmpty()) {
                continue;
            }
            PermissionDecision decision = toDecision(rule.getBehavior());
            if (decision == null) {
                continue;
            }
            builder.rule(
                    rule.getToolName(),
                    rule.getRuleContent() == null ? "" : rule.getRuleContent(),
                    decision);
        }
    }

    private static PermissionDecision toDecision(PermissionBehavior behavior) {
        if (behavior == null) {
            return null;
        }
        switch (behavior) {
            case ALLOW:
                return PermissionDecision.ALLOW;
            case ASK:
                return PermissionDecision.ASK;
            case DENY:
                return PermissionDecision.DENY;
            default:
                return null;
        }
    }
}
