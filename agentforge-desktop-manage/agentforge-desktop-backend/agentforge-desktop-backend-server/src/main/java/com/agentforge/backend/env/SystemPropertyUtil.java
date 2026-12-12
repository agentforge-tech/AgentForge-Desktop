package com.agentforge.backend.env;

import lombok.extern.slf4j.Slf4j;

import java.io.File;

/**
 * @description 系统配置项变量
 * @author changlu
 * @date 2025/11/30 11:39
 */
@Slf4j
public class SystemPropertyUtil {

    /** 显式指定 conf 目录（或 application.yaml 文件）；环境变量优先于系统属性。 */
    private static final String CONF_OVERRIDE_ENV = "AGENTFORGE_BACKEND_CONF";
    private static final String CONF_OVERRIDE_PROPERTY = "agentforge.backend.conf";

    /** 沿目录向上查找的最大层级。 */
    private static final int MAX_ANCESTORS = 8;

    /** 从仓库根目录定位本工程 conf 的相对路径（支持从仓库根启动）。 */
    private static final String REPO_CONF_RELATIVE =
            "agentforge-desktop-manage" + File.separator + "agentforge-desktop-backend" + File.separator + "conf";

    /**
     * 设置系统配置路径：
     *
     * <ul>
     *   <li>user.dir - conf 所在的工程根目录</li>
     *   <li>user.dir.conf - ${user.dir}/conf</li>
     * </ul>
     *
     * <p>查找顺序：
     *
     * <ol>
     *   <li>环境变量 AGENTFORGE_BACKEND_CONF / 系统属性 agentforge.backend.conf 显式指定；
     *   <li>从当前目录逐级向上查找含 application.yaml 的 conf 目录（兼容任意深度的启动目录）；
     *   <li>同层级检查 agentforge-desktop-manage/agentforge-desktop-backend/conf（支持从仓库根目录启动）；
     *   <li>兜底使用当前目录下的 conf（保持原行为，缺失时由 Spring 报出明确错误）。
     * </ol>
     */
    public static void setSystemUserDir() {
        File confDir = resolveConfDir();
        File root = confDir.getParentFile();
        System.setProperty("user.dir", root.getAbsolutePath());
        System.setProperty("user.dir.conf", confDir.getAbsolutePath());
        log.info("Config path: {}", confDir.getAbsolutePath());
    }

    public static String getSystemUserDir() {
        return System.getProperty("user.dir.conf");
    }

    private static File resolveConfDir() {
        File override = resolveOverride();
        if (override != null) {
            return override;
        }

        File cwd = new File(System.getProperty("user.dir")).getAbsoluteFile();
        File fallback = null;
        File dir = cwd;
        for (int depth = 0; dir != null && depth < MAX_ANCESTORS; depth++, dir = dir.getParentFile()) {
            File direct = new File(dir, "conf");
            if (hasApplicationYaml(direct)) {
                return direct;
            }
            if (fallback == null && direct.isDirectory()) {
                fallback = direct;
            }
            File module = new File(dir, REPO_CONF_RELATIVE);
            if (hasApplicationYaml(module)) {
                return module;
            }
        }
        return fallback != null ? fallback : new File(cwd, "conf");
    }

    private static File resolveOverride() {
        String value = System.getenv(CONF_OVERRIDE_ENV);
        if (value == null || value.trim().isEmpty()) {
            value = System.getProperty(CONF_OVERRIDE_PROPERTY);
        }
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        File target = new File(value.trim()).getAbsoluteFile();
        if (target.isFile()) {
            target = target.getParentFile();
        }
        if (target.isDirectory()) {
            log.info("Using explicit conf override: {}", target.getAbsolutePath());
            return target;
        }
        log.warn(
                "Ignoring invalid {}={}: not a directory or application.yaml",
                CONF_OVERRIDE_ENV,
                value);
        return null;
    }

    private static boolean hasApplicationYaml(File dir) {
        return dir != null
                && dir.isDirectory()
                && new File(dir, "application.yaml").isFile();
    }
}
