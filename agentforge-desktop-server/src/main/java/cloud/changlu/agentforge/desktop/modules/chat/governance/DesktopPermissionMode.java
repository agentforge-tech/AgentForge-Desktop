package cloud.changlu.agentforge.desktop.modules.chat.governance;

import cloud.changlu.agentforge.agent.component.governance.permission.domain.PermissionMode;

/**
 * 桌面端权限模式（前端 mode 字段 → 框架 PermissionMode 的唯一映射）。
 *
 * <p>前端约定：{@code 1} = 默认权限，{@code 2} = 完全访问（BYPASS）。定时任务无人值守运行也统一走 {@link #BYPASS}，从而不启用 ask_user
 * 与审批规则。
 */
public enum DesktopPermissionMode {

    /** 默认权限：启用 ask_user，并对高风险命令与能力模块规则发起审批。 */
    DEFAULT(1, PermissionMode.DEFAULT, "默认权限"),

    /** 完全访问：放行全部工具，不启用人工中断（定时任务无人值守使用）。 */
    BYPASS(2, PermissionMode.BYPASS, "完全访问");

    private final int code;
    private final PermissionMode permissionMode;
    private final String label;

    DesktopPermissionMode(int code, PermissionMode permissionMode, String label) {
        this.code = code;
        this.permissionMode = permissionMode;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public PermissionMode getPermissionMode() {
        return permissionMode;
    }

    public String getLabel() {
        return label;
    }

    public boolean isBypass() {
        return this == BYPASS;
    }

    /** 解析前端 mode 字段；未知值一律回退 {@link #DEFAULT}。 */
    public static DesktopPermissionMode fromCode(Integer code) {
        if (code != null) {
            for (DesktopPermissionMode mode : values()) {
                if (mode.code == code) {
                    return mode;
                }
            }
        }
        return DEFAULT;
    }

    /** 直接解析为框架 {@link PermissionMode}。 */
    public static PermissionMode resolve(Integer code) {
        return fromCode(code).permissionMode;
    }
}
