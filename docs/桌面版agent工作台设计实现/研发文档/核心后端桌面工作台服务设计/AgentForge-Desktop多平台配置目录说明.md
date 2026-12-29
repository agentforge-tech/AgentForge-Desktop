# AgentForge Desktop 多平台配置目录说明

## 1. 文档目的

本文说明 AgentForge Desktop 在 macOS / Windows / Linux 多平台下的本地配置目录约定，重点回答：

- 各平台默认配置根目录在哪里；
- 根目录由哪段代码决定，前后端如何保持一致；
- 根目录下有哪些固定子目录和文件；
- 不同平台安装目录和运行时资源路径有什么差异；
- 开发态与安装态路径有什么差异；
- 如何通过环境变量或启动参数覆盖根目录；
- 平台间容易混淆的路径与排查方法。

本文以开源仓库当前实现为准，不包含代码改造方案。

---

## 2. 多平台配置根目录总览

### 2.1 核心结论

各平台默认的用户配置根目录都是用户 home 下的 `.agentforge-desktop`：

| 平台 | 默认配置根目录 |
| --- | --- |
| macOS | `/Users/<用户名>/.agentforge-desktop` |
| Windows | `C:\Users\<用户名>\.agentforge-desktop` |
| Linux | `/home/<用户名>/.agentforge-desktop` |

注意：

- 开源仓库目录名统一是 `.agentforge-desktop`；
- Windows 下没有使用 `%APPDATA%`、`%LOCALAPPDATA%`、`ProgramData` 等 Windows 专用配置目录；
- 前后端共用同一个配置根目录，确保配置与 SQLite 数据同源；
- 各平台的差异主要体现在 **安装目录、运行时资源路径、可执行文件名**，而不是配置根目录本身。

### 2.2 结构对比

```text
macOS
├── 配置根目录：/Users/<用户名>/.agentforge-desktop
├── 安装目录：/Applications/AgentForge Desktop.app
└── 运行时资源：/Applications/AgentForge Desktop.app/Contents/Resources/runtime

Windows
├── 配置根目录：C:\Users\<用户名>\.agentforge-desktop
├── 安装目录：C:\Users\<用户名>\AppData\Local\Programs\AgentForge Desktop\
└── 运行时资源：<安装目录>\resources\runtime

Linux（当前仅按通用 home 逻辑解析，未单独打包）
├── 配置根目录：/home/<用户名>/.agentforge-desktop
└── 运行时资源：<应用目录>/resources/runtime
```

---

## 3. 根目录的唯一解析入口

### 3.1 Electron 主进程

根目录由 `agentforge-desktop-ui/electron/main.mjs` 中的 `desktopRootDir()` 决定：

```js
function desktopRootDir() {
  return process.env.AGENTFORGE_DESKTOP_ROOT_DIR
    ? path.resolve(process.env.AGENTFORGE_DESKTOP_ROOT_DIR)
    : path.join(app.getPath('home'), '.agentforge-desktop')
}
```

Electron 的 `app.getPath('home')` 在各平台的默认值：

| 平台 | `app.getPath('home')` |
| --- | --- |
| macOS | `/Users/<用户名>` |
| Windows | `C:\Users\<用户名>` |
| Linux | `/home/<用户名>` |

因此三端都会落到 `<home>/.agentforge-desktop`。

### 3.2 后端 JVM

主进程启动 Java 子进程时，会把同一个根目录通过参数传给后端：

```text
--agentforge.desktop.root-dir=<rootDir>
```

源码位置在 `electron/main.mjs` 的 `startBackend()` 中：

```js
`--agentforge.desktop.root-dir=${rootDir}`
```

`DesktopProperties` 自身保留了默认值，用于 IDE 独立启动或外部进程启动场景：

```java
private String rootDir = System.getProperty("user.home") + "/.agentforge-desktop";
```

在 macOS / Windows / Linux 上，`System.getProperty("user.home")` 分别对应各平台的用户目录，因此外部启动时的默认路径与 Electron 启动路径一致。

---

## 4. 配置根目录下的固定结构

三端配置根目录内部结构一致：

```text
<配置根目录>
├── conf
│   ├── config.json              # Agent 配置（Agent、模型关联、记忆窗口等）
│   ├── models.json              # 模型配置
│   └── settings.json            # 系统设置，由 Electron 主进程读写
├── data
│   └── agentforge-desktop.db    # SQLite 数据库
├── skills                       # 全局 Skill 目录
├── workspace                    # 默认工作空间
├── logs                         # 日志目录
├── account
│   └── session.enc              # 平台账号会话加密文件
└── tools
    ├── rg\
    │   └── <version>\
    │       └── rg（Windows 为 rg.exe）  # 用户级 ripgrep
    ├── .download\               # ripgrep 在线下载临时目录
    └── bin\
        └── agentforge-sh        # Unix shell 包装脚本（仅 Unix 平台生成）
```

### 4.1 各部分对应代码

| 路径 | 代码位置 | 说明 |
| --- | --- | --- |
| `conf/config.json` | `DesktopProperties#configPath()` | Agent 配置 |
| `conf/models.json` | `DesktopProperties#modelsPath()` | 模型配置 |
| `conf/settings.json` | `electron/main.mjs#systemSettingsPath()` | 系统配置 |
| `data/agentforge-desktop.db` | `DesktopProperties#dbPath()`、`DesktopDataSourceConfig` | SQLite 数据库 |
| `skills` | `DesktopProperties#globalSkillRoot()` | 全局 Skill 根目录 |
| `workspace` | `WorkspaceService`、`WorkspaceBindingService`、`AgentRuntimeService` | 默认工作空间 |
| `logs` | `DesktopDataSourceConfig` | 日志目录 |
| `account/session.enc` | `AccountSessionStore`、`AccountService` | 账号会话持久化 |
| `tools/rg/<version>/rg` 或 `rg.exe` | `electron/enhancements.mjs` | 用户级 ripgrep |
| `tools/.download` | `electron/enhancements.mjs` | ripgrep 下载临时目录 |
| `tools/bin/agentforge-sh` | `electron/enhancements.mjs#ensureShellWrapper()` | Unix shell 包装脚本，Windows 不创建 |

### 4.2 平台差异说明

| 项目 | macOS / Linux | Windows |
| --- | --- | --- |
| Java 可执行文件 | `java` | `java.exe` |
| ripgrep 可执行文件 | `rg` | `rg.exe` |
| shell 包装脚本 | 生成 `tools/bin/agentforge-sh` | 不生成 |
| 配置根目录名 | `.agentforge-desktop` | `.agentforge-desktop` |
| 系统设置路径分隔符 | `/` | `\` |

补充：

- `rg.exe` 同样落在 `C:\Users\<用户名>\.agentforge-desktop\tools\rg\<version>\rg.exe`；
- `tools\bin\agentforge-sh` 是 Unix 包装脚本，`ensureShellWrapper()` 在 Windows 下直接返回空；
- `.download` 仅在触发在线下载 ripgrep 时产生；
- `account`、`logs`、`workspace`、`skills` 等目录在首次启动或对应功能使用时自动创建。

---

## 5. 各平台安装目录与运行时资源

### 5.1 macOS 安装态

```text
/Applications/AgentForge Desktop.app/
└── Contents/
    ├── MacOS/
    │   └── AgentForge Desktop
    └── Resources/
        ├── app.asar
        └── runtime/
            ├── jre/
            │   └── bin/java
            ├── server/
            │   └── agentforge-desktop-server.jar
            └── tools/
```

- `app.isPackaged` 为真时，运行时资源从 `process.resourcesPath` 读取；
- macOS 的 `process.resourcesPath` 指向 `.app/Contents/Resources`。

### 5.2 Windows 安装态

```text
C:\Users\<用户名>\AppData\Local\Programs\AgentForge Desktop\
├── AgentForge Desktop.exe
└── resources\
    ├── app.asar
    └── runtime\
        ├── jre\
        │   └── bin\java.exe
        ├── server\
        │   └── agentforge-desktop-server.jar
        └── tools\
```

- Windows 的 `process.resourcesPath` 指向 `<安装目录>\resources`；
- `java.exe` 在 `resources\runtime\jre\bin\java.exe`；
- 后端 JAR 在 `resources\runtime\server\agentforge-desktop-server.jar`；
- 内置工具在 `resources\runtime\tools`。

### 5.3 配置目录与安装目录的关系

配置根目录与安装目录相互独立：

- 安装目录存放应用可执行文件、`app.asar`、`resources/runtime` 等程序资源；
- 配置根目录存放用户配置、数据库、skills、workspace、日志、用户级工具等运行期数据；
- 两者不要混淆，升级或重装安装目录不会影响配置根目录中的用户数据。

---

## 6. 根目录覆盖方式

### 6.1 环境变量覆盖

各平台统一支持：

```bash
AGENTFORGE_DESKTOP_ROOT_DIR=/path/to/data
```

Windows PowerShell：

```powershell
$env:AGENTFORGE_DESKTOP_ROOT_DIR = "D:\AgentForgeData\.agentforge-desktop"
```

Windows CMD：

```bat
set AGENTFORGE_DESKTOP_ROOT_DIR=D:\AgentForgeData\.agentforge-desktop
```

设置后：

- Electron `desktopRootDir()` 优先使用该路径；
- 后端通过 `--agentforge.desktop.root-dir` 使用同一路径；
- `conf/settings.json`、`conf/config.json`、`conf/models.json`、`data/agentforge-desktop.db` 全部落在该目录下。

### 6.2 启动参数覆盖

后端独立启动时可以直接传：

```text
--agentforge.desktop.root-dir=/path/to/data
```

或：

```text
-Dagentforge.desktop.root-dir=/path/to/data
```

Windows 示例：

```text
--agentforge.desktop.root-dir=D:\AgentForgeData\.agentforge-desktop
```

---

## 7. 开发态与安装态路径差异

### 7.1 开发态

使用 `desktop:dev` 等开发脚本时，未设置 `AGENTFORGE_DESKTOP_ROOT_DIR` 的情况下，开发脚本使用工程内目录：

```text
agentforge-desktop-ui/.agentforge-dev
```

由 `scripts/dev/desktop-dev.mjs` 指定：

```js
const rootDir = process.env.AGENTFORGE_DESKTOP_ROOT_DIR || path.join(uiDir, '.agentforge-dev')
```

### 7.2 安装态

正式安装后，Electron 未设置环境变量时使用：

```text
<用户 home>/.agentforge-desktop
```

即：

- macOS：`/Users/<用户名>/.agentforge-desktop`
- Windows：`C:\Users\<用户名>\.agentforge-desktop`
- Linux：`/home/<用户名>/.agentforge-desktop`

### 7.3 手工运行后端

通过 IDE 或命令行直接启动 `agentforge-desktop-server`，未指定根目录时同样使用：

```text
<用户 home>/.agentforge-desktop
```

---

## 8. 多平台常见路径对照表

### 8.1 用户配置目录

| 用途 | macOS | Windows |
| --- | --- | --- |
| 配置根目录 | `/Users/<用户名>/.agentforge-desktop` | `C:\Users\<用户名>\.agentforge-desktop` |
| 系统设置 | `.../.agentforge-desktop/conf/settings.json` | `...\.agentforge-desktop\conf\settings.json` |
| Agent 配置 | `.../.agentforge-desktop/conf/config.json` | `...\.agentforge-desktop\conf\config.json` |
| 模型配置 | `.../.agentforge-desktop/conf/models.json` | `...\.agentforge-desktop\conf\models.json` |
| SQLite 数据库 | `.../.agentforge-desktop/data/agentforge-desktop.db` | `...\.agentforge-desktop\data\agentforge-desktop.db` |
| 全局 Skills | `.../.agentforge-desktop/skills` | `...\.agentforge-desktop\skills` |
| 默认工作空间 | `.../.agentforge-desktop/workspace` | `...\.agentforge-desktop\workspace` |
| 日志目录 | `.../.agentforge-desktop/logs` | `...\.agentforge-desktop\logs` |
| 账号会话 | `.../.agentforge-desktop/account/session.enc` | `...\.agentforge-desktop\account\session.enc` |
| 用户级 ripgrep | `.../.agentforge-desktop/tools/rg/<version>/rg` | `...\.agentforge-desktop\tools\rg\<version>\rg.exe` |
| 开发态根目录 | `AgentForge-Desktop/agentforge-desktop-ui/.agentforge-dev` | `AgentForge-Desktop\agentforge-desktop-ui\.agentforge-dev` |

### 8.2 安装目录与运行时资源

| 用途 | macOS | Windows |
| --- | --- | --- |
| 应用主体 | `/Applications/...app` | `<安装目录>\...exe` |
| 运行时资源根 | `.../Contents/Resources/runtime` | `<安装目录>\resources\runtime` |
| Java | `runtime/jre/bin/java` | `runtime\jre\bin\java.exe` |
| 后端 JAR | `runtime/server/agentforge-desktop-server.jar` | `runtime\server\agentforge-desktop-server.jar` |
| 内置工具 | `runtime/tools` | `runtime\tools` |

### 8.3 系统临时目录

- 剪贴板图片临时目录：`app.getPath('temp')/agentforge-clipboard`；
- Windows 下为 `%TEMP%\agentforge-clipboard`，macOS 下为 `$TMPDIR/agentforge-clipboard`（由 Electron `app.getPath('temp')` 决定）。

---

## 9. 排查建议

如果某平台找不到配置或数据，按以下顺序检查：

1. 是否设置了 `AGENTFORGE_DESKTOP_ROOT_DIR`；
2. 是否通过 `--agentforge.desktop.root-dir` 指定了其他目录；
3. 当前是开发态还是安装态；
4. 是否把安装目录的 `resources/runtime` 与用户配置根目录混淆；
5. Windows 下是否把 `rg.exe` 与 macOS/Linux 的 `rg` 混淆；
6. 是否在 Windows 下期待出现 Unix shell 包装脚本 `tools/bin/agentforge-sh`（Windows 不会生成）。
