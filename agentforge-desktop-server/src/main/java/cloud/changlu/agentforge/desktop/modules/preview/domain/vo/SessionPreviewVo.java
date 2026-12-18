package cloud.changlu.agentforge.desktop.modules.preview.domain.vo;

import com.fasterxml.jackson.databind.JsonNode;

public class SessionPreviewVo {
    private String sessionId;
    private JsonNode previewContent;

    public SessionPreviewVo() {}

    public SessionPreviewVo(String sessionId, JsonNode previewContent) {
        this.sessionId = sessionId;
        this.previewContent = previewContent;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public JsonNode getPreviewContent() {
        return previewContent;
    }

    public void setPreviewContent(JsonNode previewContent) {
        this.previewContent = previewContent;
    }
}
