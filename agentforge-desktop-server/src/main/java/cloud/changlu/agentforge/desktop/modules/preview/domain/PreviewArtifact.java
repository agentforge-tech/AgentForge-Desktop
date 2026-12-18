package cloud.changlu.agentforge.desktop.modules.preview.domain;

public class PreviewArtifact {
    private Integer index;
    private String name;
    private String path;
    private String type;
    private String fileType;
    private Long size;
    private String previewKind;

    public Integer getIndex() {
        return index;
    }

    public void setIndex(Integer index) {
        this.index = index;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getFileType() {
        return fileType;
    }

    public void setFileType(String fileType) {
        this.fileType = fileType;
    }

    public Long getSize() {
        return size;
    }

    public void setSize(Long size) {
        this.size = size;
    }

    public String getPreviewKind() {
        return previewKind;
    }

    public void setPreviewKind(String previewKind) {
        this.previewKind = previewKind;
    }
}
