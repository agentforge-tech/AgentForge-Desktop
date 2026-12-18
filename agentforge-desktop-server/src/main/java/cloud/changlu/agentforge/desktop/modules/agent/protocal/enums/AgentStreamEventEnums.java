package cloud.changlu.agentforge.desktop.modules.agent.protocal.enums;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** 桌面端自定义流式事件枚举，补充 AgentForge service-protocol 的事件定义。 */
public final class AgentStreamEventEnums {

    /** 桌面端扩展的事件枚举。 */
    public enum EventEnum {
        SESSION("session", "会话事件", TypeEnum.TITLE),
        PREVIEW("preview", "资源产物事件", TypeEnum.RESOURCE),
        CONTEXT("context", "上下文用量事件", TypeEnum.USAGE);

        private final String code;
        private final String message;
        private final Set<TypeEnum> types;

        EventEnum(String code, String message, TypeEnum... types) {
            this.code = code;
            this.message = message;
            this.types =
                    types.length == 0
                            ? Collections.<TypeEnum>emptySet()
                            : Collections.unmodifiableSet(EnumSet.of(types[0], types));
        }

        public String getCode() {
            return code;
        }

        public String getMessage() {
            return message;
        }

        public Set<TypeEnum> getTypes() {
            return types;
        }

        public boolean supports(TypeEnum type) {
            return types.contains(type);
        }
    }

    /** 桌面端事件类型枚举。 */
    public enum TypeEnum {
        TITLE("title", "会话标题更新"),
        RESOURCE("resource", "会话资源产物列表"),
        USAGE("usage", "上下文 token 用量");

        private final String code;
        private final String message;

        TypeEnum(String code, String message) {
            this.code = code;
            this.message = message;
        }

        public String getCode() {
            return code;
        }

        public String getMessage() {
            return message;
        }
    }

    private AgentStreamEventEnums() {}
}
