package cloud.changlu.agentforge.desktop.modules.workspace.domain;

public class WorkspaceImportReq {
    private String name;
    private String folderPath;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFolderPath() {
        return folderPath;
    }

    public void setFolderPath(String folderPath) {
        this.folderPath = folderPath;
    }
}
