package cloud.changlu.agentforge.desktop.modules.account.agent.tools.common;

/** 桌面平台资源 Tool 的执行上下文。 */
public final class PlatformToolContext {
    private final Long userId;
    private final String token;
    private final String baseUrl;
    private final String configAid;
    private final Long configVersion;

    public PlatformToolContext(
            Long userId, String token, String baseUrl, String configAid, Long configVersion) {
        this.userId = userId;
        this.token = token;
        this.baseUrl = baseUrl;
        this.configAid = configAid;
        this.configVersion = configVersion;
    }

    public Long getUserId() {
        return userId;
    }

    public String getToken() {
        return token;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getConfigAid() {
        return configAid;
    }

    public Long getConfigVersion() {
        return configVersion;
    }

    /** 从默认配置 aid（{userId}-default-desktop）中解析平台用户 ID。 */
    public static Long parseUserId(String configAid) {
        if (configAid == null) return null;
        int index = configAid.indexOf("-default-desktop");
        if (index <= 0) return null;
        try {
            return Long.valueOf(configAid.substring(0, index));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
