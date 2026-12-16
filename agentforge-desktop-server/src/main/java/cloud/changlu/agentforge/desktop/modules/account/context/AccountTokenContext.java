package cloud.changlu.agentforge.desktop.modules.account.context;

/**
 * 桌面端当前请求携带的平台登录 Token 上下文。
 *
 * <p>平台登录 Token（JWT）由客户端持有并在每次请求的 {@code Authorization: Bearer <token>}
 * 中带回来；桌面服务不落盘保存 Token，只在单次请求内用 ThreadLocal 传递给账号服务。
 *
 * @author changlu
 * @date 2026-12-16
 */
public final class AccountTokenContext {
    private static final ThreadLocal<String> TOKEN = new ThreadLocal<String>();

    private AccountTokenContext() {}

    public static void set(String token) {
        if (token == null || token.trim().isEmpty()) {
            TOKEN.remove();
            return;
        }
        TOKEN.set(token.trim());
    }

    public static String current() {
        String token = TOKEN.get();
        return token == null ? "" : token;
    }

    public static void clear() {
        TOKEN.remove();
    }
}
