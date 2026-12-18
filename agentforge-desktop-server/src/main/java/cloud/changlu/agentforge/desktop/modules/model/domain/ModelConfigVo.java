package cloud.changlu.agentforge.desktop.modules.model.domain;

public class ModelConfigVo {
    private ModelSource source = ModelSource.LOCAL;
    private String priceLabel;

    public ModelSource getSource() {
        return source;
    }

    public void setSource(ModelSource source) {
        this.source = source;
    }

    public String getPriceLabel() {
        return priceLabel;
    }

    public void setPriceLabel(String v) {
        priceLabel = v;
    }

    private Long id;
    private String name;
    private Integer provider;
    private Integer modelType;
    private String modelName;
    private String url;
    private String apiKey;
    private Boolean supportsImage;
    private String createTime;
    private String modifyTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Integer getProvider() {
        return provider;
    }

    public void setProvider(Integer provider) {
        this.provider = provider;
    }

    public Integer getModelType() {
        return modelType;
    }

    public void setModelType(Integer modelType) {
        this.modelType = modelType;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public Boolean getSupportsImage() {
        return supportsImage;
    }

    public void setSupportsImage(Boolean supportsImage) {
        this.supportsImage = supportsImage;
    }

    public String getCreateTime() {
        return createTime;
    }

    public void setCreateTime(String createTime) {
        this.createTime = createTime;
    }

    public String getModifyTime() {
        return modifyTime;
    }

    public void setModifyTime(String modifyTime) {
        this.modifyTime = modifyTime;
    }
}
