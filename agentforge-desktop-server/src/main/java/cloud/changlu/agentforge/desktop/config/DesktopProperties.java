package cloud.changlu.agentforge.desktop.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.nio.file.Paths;

@Component
@ConfigurationProperties(prefix = "agentforge.desktop")
public class DesktopProperties {

    private String rootDir = System.getProperty("user.home") + "/.agenthub-desktop";
    private String token = "";
    private String configFile = "";
    private long cancelWaitTimeoutMs = 15000L;
    private long cancelPollIntervalMs = 200L;
    private String chatEventStoreType = "sqlite";
    // Agent 工具命令使用的 shell：桌面端会传入"自带 PATH 的包装脚本"，保证 rg 等工具一定能被解析到。
    private String shell = "";
    private final Account account = new Account(true, "http://127.0.0.1:17543");
    private final Model model = new Model();
    private final Skills skills = new Skills();

    /** 模型调用配置。 */
    public static class Model {
        /**
         * 单次模型请求的读超时（秒）。默认 600s（10 分钟）；用于尽快发现 provider/网络卡死的流式调用，
         * 避免默认的 2 小时读超时导致任务长时间挂起。
         */
        private int timeoutSeconds = 600;

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }
    }

    public Model getModel() {
        return model;
    }

    /** 内置 Skill 同步配置。 */
    public static class Skills {
        /** 内置 Skill 目录名前缀；默认 ags-。 */
        private String builtinPrefix = "ags-";

        public String getBuiltinPrefix() {
            return builtinPrefix == null || builtinPrefix.trim().isEmpty()
                    ? "ags-"
                    : builtinPrefix.trim();
        }

        public void setBuiltinPrefix(String builtinPrefix) {
            this.builtinPrefix = builtinPrefix;
        }
    }

    public Skills getSkills() {
        return skills;
    }

    /** 平台账号接入配置：是否配置了统一后台，以及登录表单预填的后台根地址。 */
    public static class Account {
        private boolean platformEnabled = false;
        private String platformBaseUrl = "";
        /** 平台 Web 页面根地址：内嵌 AgentHub 页面使用，默认 http://127.0.0.1:81。 */
        private String platformWebBaseUrl = "http://127.0.0.1:81";

        public Account(boolean platformEnabled, String platformBaseUrl) {
            this.platformEnabled = platformEnabled;
            this.platformBaseUrl = platformBaseUrl;
        }

        public boolean isPlatformEnabled() {
            return platformEnabled;
        }

        public void setPlatformEnabled(boolean platformEnabled) {
            this.platformEnabled = platformEnabled;
        }

        public String getPlatformBaseUrl() {
            return platformBaseUrl;
        }

        public void setPlatformBaseUrl(String platformBaseUrl) {
            this.platformBaseUrl = platformBaseUrl;
        }

        public String getPlatformWebBaseUrl() {
            return platformWebBaseUrl;
        }

        public void setPlatformWebBaseUrl(String platformWebBaseUrl) {
            this.platformWebBaseUrl = platformWebBaseUrl;
        }
    }

    public Account getAccount() {
        return account;
    }

    public Path rootPath() {
        return Paths.get(rootDir).toAbsolutePath().normalize();
    }

    public Path configPath() {
        if (configFile != null && !configFile.trim().isEmpty()) {
            return Paths.get(configFile.trim()).toAbsolutePath().normalize();
        }
        return rootPath().resolve("conf").resolve("config.json");
    }

    public Path modelsPath() {
        return configPath().resolveSibling("models.json");
    }

    public Path legacyConfigPath() {
        return rootPath().resolve("config.json");
    }

    public Path dbPath() {
        return rootPath().resolve("data").resolve("agentforge-desktop.db");
    }

    public Path globalSkillRoot() {
        return rootPath().resolve("skills");
    }

    public String getRootDir() {
        return rootDir;
    }

    public void setRootDir(String rootDir) {
        this.rootDir = rootDir;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getConfigFile() {
        return configFile;
    }

    public void setConfigFile(String configFile) {
        this.configFile = configFile;
    }

    public long getCancelWaitTimeoutMs() {
        return cancelWaitTimeoutMs;
    }

    public void setCancelWaitTimeoutMs(long cancelWaitTimeoutMs) {
        this.cancelWaitTimeoutMs = cancelWaitTimeoutMs;
    }

    public long getCancelPollIntervalMs() {
        return cancelPollIntervalMs;
    }

    public void setCancelPollIntervalMs(long cancelPollIntervalMs) {
        this.cancelPollIntervalMs = cancelPollIntervalMs;
    }

    public String getChatEventStoreType() {
        return chatEventStoreType;
    }

    public void setChatEventStoreType(String chatEventStoreType) {
        this.chatEventStoreType = chatEventStoreType;
    }

    public String getShell() {
        return shell;
    }

    public void setShell(String shell) {
        this.shell = shell;
    }
}
