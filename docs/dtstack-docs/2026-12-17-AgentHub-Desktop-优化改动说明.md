# AgentHub Desktop 优化改动说明

> 日期：2026-12-17
> 范围：品牌更名、Logo 替换、默认配置路径、后端端口、AI 名称与内置系统提示词
> 状态：代码已改动并通过构建/编译验证；后端需重启后生效

---

## 1. 改动概览

| 类别 | 改动前 | 改动后 |
| --- | --- | --- |
| 产品品牌 | AgentForge Desktop | AgentHub Desktop |
| npm 包名 | agentforge-desktop-ui | agenthub-desktop-ui |
| 默认数据根目录 | `~/.agentforge-desktop` | `~/.agenthub-desktop` |
| 开发数据目录 | `.agentforge-dev` | `.agenthub-dev` |
| 后端默认端口 | 43179 | 43180 |
| 默认 Agent 名称 | AgentForge Desktop | AgentHub Desktop |
| 默认欢迎语 | 有问题，找AgentForge | 有问题，找AgentHub Desktop |
| 内置系统提示词 | 你是 AgentForge Desktop Coding Agent… | 你是 AgentHub Desktop Coding Agent… |
| Logo | 旧图形 Logo | dtstack-logo.png（袋鼠云 DTSTACK） |

---

## 2. 品牌更名（AgentForge Desktop → AgentHub Desktop）

### 2.1 Electron 外壳

| 文件 | 改动 |
| --- | --- |
| `agentforge-desktop-ui/electron/main.mjs` | 窗口标题、启动失败弹窗改为 `AgentHub Desktop` |
| `agentforge-desktop-ui/index.html` | `<title>` 改为 `AgentHub Desktop`，补充 meta description |
| `agentforge-desktop-ui/package.json` | `name`、`description`、`build.productName`、`author` 更新 |
| `agentforge-desktop-ui/package-lock.json` | 包名同步为 `agenthub-desktop-ui` |
| `agentforge-desktop-ui/scripts/conf/package.json` | `appName` 改为 `AgentHub Desktop` |
| `agentforge-desktop-ui/scripts/lib/package-config.mjs` | 默认 appName 兜底值更新 |
| `agentforge-desktop-ui/electron/enhancements.mjs` | 自动生成能力文件头部注释更新 |

### 2.2 前端界面

| 文件 | 改动 |
| --- | --- |
| `src/router/index.js` | 页面 title 后缀改为 `· AgentHub Desktop` |
| `src/components/AppNavRail.vue` | 品牌 title 更新，角标 `AF` → `AH` |
| `public/favicon.svg` | 角标文字 `AF` → `AH` |
| `src/constants/appMeta.js` | `APP_NAME` 默认值兜底更新 |
| `src/components/account/AccountPanel.vue` | `appName` 默认值兜底更新 |
| `src/pages/workbench/ChatWorkbench.vue` | 头像 alt/默认名、默认助手名称与描述、欢迎语兜底更新 |
| `src/pages/agents/AgentConfigPage.vue` | 名称输入框 placeholder 改为 `例如 AgentHub 助手` |

---

## 3. Logo 替换

将提供的 `dtstack-logo.png` 复制到三处资源位置：

| 文件 | 用途 | 说明 |
| --- | --- | --- |
| `agentforge-desktop-ui/public/logo.png` | 页面 favicon / 默认品牌图 | 原图 1814×2000 |
| `agentforge-desktop-ui/src/assets/agent-logo.png` | 应用内默认 Agent 品牌图 | 原图 1814×2000 |
| `agentforge-desktop-ui/scripts/conf/assets/app-logo.png` | 打包应用图标 | electron-builder 要求正方形，已白底补齐为 2000×2000 |

> 打包配置 `scripts/lib/package-config.mjs` 会校验图标为正方形且 ≥512px，补边后校验通过。

---

## 4. 默认配置路径调整

默认数据根目录由 `~/.agentforge-desktop` 调整为 `~/.agenthub-desktop`；开发模式临时目录由 `.agentforge-dev` 调整为 `.agenthub-dev`。

### 4.1 Electron / 前端

| 文件 | 改动 |
| --- | --- |
| `agentforge-desktop-ui/electron/main.mjs` | `desktopRootDir()` 默认目录改为 `.agenthub-desktop` |
| `agentforge-desktop-ui/src/components/ConfigDrawer.vue` | 工具目录提示改为 `~/.agenthub-desktop/tools` |
| `agentforge-desktop-ui/src/pages/agents/AgentConfigPage.vue` | 配置说明路径改为 `~/.agenthub-desktop/conf/config.json` |
| `agentforge-desktop-ui/scripts/lib/paths.mjs` | `devDataDir` 改为 `.agenthub-dev` |
| `agentforge-desktop-ui/scripts/dev/desktop-dev.mjs` | 开发根目录默认值改为 `.agenthub-dev` |

### 4.2 后端

| 文件 | 改动 |
| --- | --- |
| `src/main/resources/application.yml` | `agentforge.desktop.root-dir` 默认值改为 `~/.agenthub-desktop` |
| `src/main/java/.../config/DesktopProperties.java` | `rootDir` 默认值改为 `.agenthub-desktop` |
| `src/main/resources/logback-spring.xml` | 安装版/开发版日志目录注释与默认值同步 |
| `bin/upgrade-sqlite.sh` | `ROOT_DIR` 默认值改为 `.agenthub-desktop` |
| `.../agent/runtime/AgentRuntimeService.java` | 包装脚本路径注释同步 |

### 4.3 工程与文档

- `.gitignore`：`.agentforge-dev/` → `.agenthub-dev/`
- `README.md` / `README.zh-CN.md`：配置与数据路径同步

---

## 5. 后端端口调整

默认端口由 `43179` 调整为 `43180`，用于规避本地端口占用（`Port 43179 was already in use`）。

| 文件 | 改动 |
| --- | --- |
| `agentforge-desktop-server/src/main/resources/application.yml` | `server.port` 默认 43180 |
| `agentforge-desktop-ui/vite.config.js` | Vite `/api` 代理默认目标 `127.0.0.1:43180` |
| `agentforge-desktop-ui/scripts/dev/desktop-dev.mjs` | 外部后端默认端口 43180 |
| `agentforge-desktop-ui/electron/main.mjs` | 空闲端口兜底值 43180；兼容探测改为「43180 失败 → 尝试 43179」 |
| `README.md` / `README.zh-CN.md` | 端口说明同步 |
| `docs/桌面版agent工作台设计实现/**` | 4 份设计/联调文档中的端口同步 |

> 仍支持覆盖：后端 `AGENTFORGE_DESKTOP_PORT`，开发外部模式 `AGENTFORGE_DESKTOP_SERVER_PORT`。

---

## 6. AI 名称与内置系统提示词

目标：让对话中 AI 回复显示的名称、内置系统提示词、默认欢迎语全部统一为 `AgentHub Desktop`。

### 6.1 内置系统提示词

| 文件 | 改动 |
| --- | --- |
| `config/DesktopAgentPrompt.java` | `DEFAULT` 首句改为「你是 AgentHub Desktop Coding Agent…」 |
| `modules/session/title/SessionTitleNamer.java` | 会话标题生成提示词改为「你是 AgentHub Desktop 的会话标题生成器」 |

### 6.2 默认 Agent 名称 / 描述 / 欢迎语

| 文件 | 改动 |
| --- | --- |
| `src/main/resources/defaults/config.json` | 名称、描述、欢迎语更新 |
| `store/DesktopConfigStore.java` | `BUILTIN_AGENT_NAME` / 描述 / 欢迎语常量更新 |

### 6.3 存量配置自动迁移

`DesktopConfigStore` 在加载配置时会做兼容迁移，现有安装无需手动删配置：

- 名称：`AgentForge Desktop` / `AgentForge 助手` / `默认 Agent` / 空 → `AgentHub Desktop`
- 描述：`AgentForge Desktop 默认 AI 助手` / 空 → `AgentHub Desktop 默认 AI 助手`
- 欢迎语：`有问题，找AgentForge` / `有问题，找 AgentHub` → `有问题，找AgentHub Desktop`
- 头像为空时补 `/logo.png`

> 已同步更新当前开发配置 `~/.agenthub-desktop/conf/config.json`。

---

## 7. 本地启动问题修复（环境级，不涉及提交代码）

本次同时排查并修复了本机启动问题，供后续参考：

1. **`Cannot find module .../vite/bin/vite.js`**
   原因：`node_modules` 未安装。处理：在 `agentforge-desktop-ui` 执行 `npm install`。
2. **macOS 提示「Electron 将对你的电脑造成伤害」**
   原因：Electron 二进制解压不完整 / 签名异常。处理：
   ```bash
   rm -rf node_modules/electron/dist
   node node_modules/electron/install.js
   xattr -cr node_modules/electron/dist
   codesign --force --deep --sign - node_modules/electron/dist/Electron.app
   codesign --verify --deep --strict node_modules/electron/dist/Electron.app
   ```
   验证：`Electron --version` 输出 `v31.7.7`。

---

## 8. 验证结果

- `agentforge-desktop-ui`：`npm run build` ✅
- `agentforge-desktop-server`：`mvn -DskipTests compile` ✅
- 启动验证：
  ```
  [AgentForge] backend ready: http://127.0.0.1:43180 (external)
  [AgentForge] renderer loaded: AgentHub Desktop
  [vite] connected.
  ```

---

## 9. 有意保留的技术标识

为避免破坏兼容性，以下内部标识未改名：

- 环境变量前缀：`AGENTFORGE_DESKTOP_*`
- 请求头：`X-AgentForge-Desktop-Token`
- 后端 JAR：`agentforge-desktop-server.jar`
- SQLite 文件名：`agentforge-desktop.db`
- 打包 `appId`：`cloud.changlu.agentforge.desktop`
- 前端 localStorage key：`agentforge.*`
- 工程目录：`agentforge-desktop-ui`、`agentforge-desktop-server`
- 控制台日志前缀：`[AgentForge]`

如需彻底去除 `agentforge` 字样（含环境变量、协议名、目录名），建议作为独立的重构任务评估兼容与迁移成本。

---

## 10. 注意事项

1. **后端需重启**：当前为外部后端模式，重新执行 `mvn spring-boot:run` 后才会使用新的系统提示词、名称与端口。
2. **旧数据不会自动迁移**：数据目录已从 `~/.agentforge-desktop` 改为 `~/.agenthub-desktop`，旧数据仍在原目录；如需要可手动复制。
3. **登录入口默认关闭**：`application.yml` 中 `platform-enabled` 当前为 `false`（沿用工作区既有改动）。
4. 文档：`docs/桌面版agent工作台设计实现/` 下的端口说明已同步为 43180。

---

## 11. 平台账号头像对接（2026-12-17 补充）

目标：登录 AgentHub 平台账号后，将平台账号头像同步到本地工作台，作为用户 Logo 展示。

### 11.1 改动模块项

| 模块项 | 改动点 |
| --- | --- |
| AgentHub SDK | `UserVo` 新增 `avatar` 字段 |
| AgentHub 登录接口 | `/open/v1/auth/login` 返回 `user.avatar`，来源 `sys_user.avatar` |
| 桌面 Server 账号服务 | 登录后归一化头像地址：相对路径补全为平台绝对地址，`http/https/data` 原样保留 |
| 桌面 Server 账号会话 | 头像随 `AccountSession.user` 保存，并通过 `/api/account/login`、`/api/account/status` 返回 |
| 桌面 UI 账号弹窗 | `AccountPanel.vue` 优先展示 `account.user.avatar`，无头像回退昵称首字母 |
| 桌面 UI 左下角账号芯片 | `ChatWorkbench.vue` 优先展示 `platformAccount.user.avatar`，无头像回退昵称首字母 |
| 样式 | `chat.css` 头像图片使用 `object-fit: cover`，保持圆形裁切 |

### 11.2 涉及文件

- `agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/account/service/impl/AccountServiceImpl.java`
- `agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/account/service/impl/AccountSession.java`
- `agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/account/domain/vo/AccountStatusVo.java`
- `agentforge-desktop-ui/src/components/account/AccountPanel.vue`
- `agentforge-desktop-ui/src/pages/workbench/ChatWorkbench.vue`
- `agentforge-desktop-ui/src/styles/chat.css`

> 详细对接说明见：[2026-12-17-AgentHub-Desktop-工作台对接改动说明.md](./2026-12-17-AgentHub-Desktop-工作台对接改动说明.md)


---

## 12. 最终命名与欢迎语（2026-12-17 补充）

- 左上角展示：**AgentHub 袋宝工作台**
- 默认 Agent 名称：**AgentHub 袋宝工作台**
- 欢迎主标题：**袋宝在，问题有解**
- 欢迎副标题：**把复杂任务装进袋子，袋宝帮你一件件搞定**

存量配置会自动迁移：

- 旧名称：`AgentForge Desktop` / `AgentHub Desktop` / `AgentForge 助手` / 空 → `AgentHub 袋宝工作台`
- 旧欢迎语：`有问题，找AgentForge` / `有问题，找 AgentHub` / `有问题，找AgentHub Desktop` / `有问题，找袋宝` → `袋宝在，问题有解`


---

## 13. 内置 Skills 自动安装（2026-12-17 补充）

### 13.1 改动模块项

| 模块项 | 改动 |
| --- | --- |
| 资源目录 | `agentforge-desktop-server/src/main/resources/skills/*.zip` |
| 启动安装器 | 新增 `BuiltinSkillInstaller`，应用启动时扫描并覆盖安装内置 Skill |
| 解压工具 | 新增 `SkillArchiveExtractor`，手动导入与内置安装共用安全校验 |
| 前缀配置 | `agentforge.desktop.skills.builtin-prefix`，默认 `ags-` |
| 清理规则 | 只管理 `ags-*`；已下线内置 Skill 自动删除；用户 Skill 不触碰 |
| 日志 | 统一 `[builtin-skills]` 前缀，打印扫描、安装、删除、失败等核心步骤 |

### 13.2 行为说明

- 每次启动主动扫描 `classpath:skills/*.zip`，按文件名顺序依次解压覆盖。
- 不引入 `manifest.json`、版本状态文件等额外机制。
- 已存在的 `ags-*` 目录先删除再安装。
- 本次 ZIP 中不存在的 `ags-*` 目录视为已下线并删除。
- 解压使用 staging + 原子移动，失败不影响其它 Skill。
- ZIP 安全校验：路径穿越、大小、文件数、`SKILL.md`、`.DS_Store`/`__MACOSX`。

### 13.3 验证

- `BuiltinSkillInstallerTest`：2/2 通过
- `agentforge-desktop-server` 编译通过

---

## 14. 登录页注册入口（2026-12-17 补充）

### 14.1 改动模块项

| 模块项 | 改动 |
| --- | --- |
| AgentHub Server | 新增 `/open/v1/auth/register`、`/open/v1/auth/send-email-code` |
| AgentHub SDK | `IGatewayAuthClient` 新增注册与邮箱验证码方法 |
| 桌面 Server | `IAccountService`、`AccountController` 新增 `/api/account/register`、`/api/account/send-email-code` |
| 桌面 UI | 登录页增加「登录 / 注册」Tab 与注册表单 |
| 桌面 API | `src/api/account/index.js` 新增注册与验证码调用 |

### 14.2 行为说明

- 注册字段：花名、邮箱、邮箱验证码、密码、确认密码。
- 邮箱验证码支持 300 秒倒计时。
- 注册成功后自动切回登录并回填邮箱。
- 注册失败展示 AgentHub 返回的业务提示。
- 注册接口无需登录态；JWT 过滤器已放行对应开放接口。

### 14.3 验证

- AgentHub SDK 集成测试：5/5 通过
- AgentHub Server 编译通过
- 桌面 Server 编译通过
- 桌面 UI 构建通过
