package cloud.changlu.agentforge.desktop.modules.session.enums;

import cloud.changlu.agentforge.agent.enums.StopResultState;

public final class SessionStatusTransfer {

    private SessionStatusTransfer() {}

    public static boolean isTerminal(SessionMessageStatusEnum status) {
        return status == SessionMessageStatusEnum.FAILED
                || status == SessionMessageStatusEnum.CANCELLED
                || status == SessionMessageStatusEnum.SUCCEEDED
                || status == SessionMessageStatusEnum.TIMEOUT_CANCELLED;
    }

    public static SessionMessageStatusEnum fromStopResult(StopResultState state) {
        if (state == null) {
            return SessionMessageStatusEnum.FAILED;
        }
        switch (state) {
            case NORMAL:
                return SessionMessageStatusEnum.SUCCEEDED;
            case CANCEL:
                return SessionMessageStatusEnum.CANCELLED;
            case MAX_STEPS:
                return SessionMessageStatusEnum.FAILED;
            default:
                return SessionMessageStatusEnum.FAILED;
        }
    }
}
