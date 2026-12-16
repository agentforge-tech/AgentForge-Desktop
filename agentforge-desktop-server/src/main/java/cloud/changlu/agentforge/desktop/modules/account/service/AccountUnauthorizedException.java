package cloud.changlu.agentforge.desktop.modules.account.service;

/**
 * 平台登录 Token 失效或账号被禁用：由控制层返回 401，触发前端清理本地 Token 并回到登录页。
 *
 * @author changlu
 * @date 2026-12-16
 */
public class AccountUnauthorizedException extends RuntimeException {
    public AccountUnauthorizedException(String message) {
        super(message);
    }
}
