package cloud.changlu.agentforge.desktop.modules.model.domain;

public class ModelConfigTestVo {
    private Long modelId;
    private Boolean success;
    private String message;

    public Long getModelId() {
        return modelId;
    }

    public void setModelId(Long modelId) {
        this.modelId = modelId;
    }

    public Boolean getSuccess() {
        return success;
    }

    public void setSuccess(Boolean success) {
        this.success = success;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
