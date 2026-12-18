package cloud.changlu.agentforge.desktop.modules.preview.domain.req;

import com.fasterxml.jackson.databind.JsonNode;

public class SessionPreviewUpsertReq {
    private String sessionId;
    private JsonNode previewContent;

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
