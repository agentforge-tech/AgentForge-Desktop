package cloud.changlu.agentforge.desktop.modules.session.enums;

/**
 * 会话渠道类别。
 *
 * <p>用于区分会话来源：普通对话会话（左侧会话列表展示）与定时任务执行会话（后台运行，
 * 不在左侧对话列表展示）。持久化到 {@code ai_agent_session.channel_type}。
 */
public enum SessionChannelTypeEnum {

    /** 正常对话：用户在左侧发起的会话。 */
    NORMAL(0, "正常对话"),

    /** 定时任务：调度执行自动产生的会话，仅在运行记录/结果中查看。 */
    SCHEDULED(1, "定时任务");

    private final Integer code;
    private final String description;

    SessionChannelTypeEnum(Integer code, String description) {
        this.code = code;
        this.description = description;
    }

    public Integer getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }

    public static SessionChannelTypeEnum getByCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (SessionChannelTypeEnum value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        return null;
    }
}
