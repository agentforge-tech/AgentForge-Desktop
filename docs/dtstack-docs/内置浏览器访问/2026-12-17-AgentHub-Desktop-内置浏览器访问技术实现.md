# AgentHub Desktop 内置浏览器访问技术实现

> 日期：2026-12-17
>
> 范围：`agentforge-desktop-ui` 登录后左侧第二个栏目、AgentHub 内嵌访问、多 Tab、登录态共享
>
> 目标：在本地工作台内提供类似浏览器多标签的 AgentHub 访问能力，并复用桌面登录态，避免二次登录

---

## 1. 背景

登录 AgentHub 后，左侧导航栏第二个图标用于打开 AgentHub 页面。该入口不作为普通工作台页面实现，而是做成一个内置浏览器容器：

- 默认打开平台 Agent 广场：`{platformWebBaseUrl}/#/openAgent`
- 支持同时打开多个页面，每个页面一个 Tab
- 点击 Agent 跳转时新增 Tab，而不是覆盖当前页面
- 复用当前桌面登录账号，内嵌页面不重复登录

实现上使用 Electron `webview`，而不是普通 `iframe`。原因是：

1. `webview` 有独立页面上下文，便于承载平台完整前端。
2. 可以拦截平台页面内的 `window.open`，转换为本地 Tab。
3. 可以通过 Electron 主进程写入平台域 Cookie，解决跨域登录态共享问题。

---

## 2. 整体架构

```text
ChatWorkbench（工作台主页面）
  └─ 左侧第二个导航按钮
       └─ AgentHubWorkspace（内置浏览器容器）
            ├─ Tab 栏
            └─ webview × N
                 └─ AgentHub 页面（#/openAgent、#/openagent/{aid}）

Electron Main
  ├─ 拦截 webview window.open，回传 URL
  ├─ 写入平台域 Cookie（Admin-Token / dt_user_id）
  └─ 生成并下发本地 Runtime Token

Local Desktop Server
  ├─ 校验 X-AgentForge-Desktop-Token
  └─ 从 Authorization 透传平台 JWT 到 AgentHub SDK
```

关键目录：

```text
agentforge-desktop-ui/
├─ src/pages/workbench/ChatWorkbench.vue
├─ src/components/AgentHubWorkspace.vue
├─ src/api/client.js
├─ src/config/platform.js
├─ electron/main.mjs
└─ electron/preload.cjs

agentforge-desktop-server/
├─ application.yml
└─ src/main/java/.../account/*
```

---

## 3. 入口与页面切换

### 3.1 左侧第二个导航按钮

文件：`src/pages/workbench/ChatWorkbench.vue`

状态：

- `externalPageOpen`：是否处于内置浏览器模式。
- 第二个按钮激活时高亮。
- 打开时隐藏普通会话侧栏和聊天主区，渲染 `AgentHubWorkspace`。
- 再次点击第二个按钮或点击工作台首页按钮，关闭内置浏览器模式。

相关方法：

```text
toggleExternalPage()   // 开关内置浏览器
showWorkbench()        // 回到本地工作台
newChat()              // 新建会话时关闭内置浏览器
openSkillManager()     // 打开技能管理时关闭内置浏览器
```

### 3.2 平台 Web 地址配置

后端配置：

```yaml
agentforge.desktop:
  account:
    platform-base-url: ${AGENTFORGE_DESKTOP_ACCOUNT_BASE_URL:http://127.0.0.1:8999}
    platform-web-base-url: ${AGENTFORGE_DESKTOP_ACCOUNT_WEB_BASE_URL:http://127.0.0.1:81}
```

约定：

| 配置 | 用途 |
| --- | --- |
| `platform-base-url` | 平台 API 根地址，用于登录、模型、SDK 调用 |
| `platform-web-base-url` | 平台 Web 页面根地址，用于内置浏览器访问 |

`/api/account/config` 返回：

```json
{
  "enabled": true,
  "platformBaseUrl": "http://127.0.0.1:8999",
  "platformWebBaseUrl": "http://127.0.0.1:81"
}
```

前端在 `src/config/platform.js` 保存 `webBaseUrl`，默认回退 `http://127.0.0.1:81`。

内置浏览器入口 URL：

```text
{platformWebBaseUrl}/#/openAgent
```

---

## 4. 多 Tab 实现

文件：`src/components/AgentHubWorkspace.vue`

### 4.1 数据结构

每个 Tab 是一个普通对象：

```js
{
  id: 1,
  title: 'Agent 广场',
  url: 'http://127.0.0.1:81/#/openAgent'
}
```

组件状态：

```text
tabs           // Tab 列表
activeTabId    // 当前激活 Tab
tabSeed        // Tab 自增 ID
resolvedBaseUrl// 解析后的平台 Web 根地址
```

### 4.2 渲染方式

每个 Tab 对应一个 `<webview>`：

```html
<webview
  v-for="tab in tabs"
  :key="'webview-' + tab.id"
  :src="tab.url"
  v-show="tab.id === activeTabId"
  allowpopups
></webview>
```

要点：

- 使用 `v-show` 而不是 `v-if`，切换 Tab 时保留页面状态。
- Tab 栏显示标题、关闭按钮、刷新按钮。
- 关闭当前 Tab 后自动激活相邻 Tab；全部关闭时重新补一个 Agent 广场 Tab。
- 相同 URL 不重复创建，直接激活已有 Tab。

### 4.3 默认 Tab

组件初始化流程：

```text
initialize()
  ├─ 解析平台 Web 地址（props 或 /api/account/config）
  ├─ 同步平台登录 Cookie
  └─ ensureSquareTab()
       └─ pushTab({ title: 'Agent 广场', url: `${base}/#/openAgent` })
```

### 4.4 点击 Agent 新开 Tab

平台 Agent 广场内部通常使用：

```js
window.open(publicUrl, '_blank')
```

Electron 主进程拦截该行为：

文件：`electron/main.mjs`

```text
webContents.on('did-attach-webview')
  └─ guest.setWindowOpenHandler(...)
       └─ 发送 'local-agent:open-external-in-panel' 到渲染进程
```

preload 暴露事件：

文件：`electron/preload.cjs`

```text
onExternalOpen(callback)
```

内置浏览器收到 URL 后：

```text
AgentHubWorkspace.openExternalUrl(url)
  ├─ 过滤非 http/https
  ├─ 如果是 Agent 广场 URL：激活已有广场 Tab
  ├─ 如果是平台内 URL 或 /#/openagent/*：同步 Cookie
  └─ pushTab({ title: 'Agent 对话', url })
```

URL 过滤规则：

- 与 `platformWebBaseUrl` 同源的页面允许打开。
- `#/openagent/{aid}` 形式的 Agent 对话页允许打开，即使其 publicUrl 的主机与配置不一致。
- 其他网页不进入内置浏览器，避免把未知第三方页面注入工作区。

### 4.5 标题与刷新

- webview `page-title-updated` 事件自动更新对应 Tab 标题。
- 刷新按钮对当前激活 webview 调用 `reload()`。
- Tab 事件监听只绑定一次，使用 `boundWebviews` 集合去重。

---

## 5. 登录态共享

内置浏览器涉及两层 Token，职责不同。

### 5.1 桌面本地 Runtime Token

这是本地 Java 服务的安全 Token，不是平台账号 Token。

生成与下发：

```text
Electron main
  ├─ 内嵌后端：启动时生成随机 Token
  ├─ 外部后端：从启动参数读取 Token
  └─ local-agent:server-info 返回 { baseUrl, token }

Renderer / api/client.js
  └─ 每个请求带 X-AgentForge-Desktop-Token
```

服务端校验：

```text
DesktopTokenFilter
  ├─ 读取 agentforge.desktop.token
  ├─ 对比 X-AgentForge-Desktop-Token
  └─ 不一致返回 401
```

作用：防止本机其他进程随意调用本地 AgentForge Runtime 接口。

### 5.2 平台登录 JWT

登录成功后：

```text
AccountPanel.login()
  ├─ 调用 /api/account/login
  ├─ 从响应中取出 token
  └─ setAccountToken(token)
       └─ localStorage['agentforge.account.token']
```

前端 API 请求：

```text
api/client.js authHeaders()
  ├─ X-AgentForge-Desktop-Token：本地 Runtime Token
  └─ Authorization: Bearer {平台 JWT}
```

服务端处理：

```text
AccountTokenFilter
  ├─ 读取 Authorization: Bearer
  ├─ 写入 AccountTokenContext
  └─ 请求结束后清理

AccountServiceImpl
  └─ 使用 AccountTokenContext 中的 JWT 调用 AgentHub SDK
```

平台 JWT 不写入桌面账号加密会话文件，只由渲染进程持有并随请求透传。

### 5.3 内嵌页面共享平台登录态

AgentHub Web 页面读取的是平台域 Cookie：

```text
Admin-Token
dt_user_id
```

因此打开 webview 前需要把桌面账号 Token 写入平台域。

流程：

```text
AgentHubWorkspace.syncPlatformSession()
  └─ window.electronAPI.setPlatformSession({
       url: platformWebBaseUrl,
       token: localStorage['agentforge.account.token'],
       userId: platformAccount.user.id
     })

preload.setPlatformSession()
  └─ ipcRenderer.invoke('local-agent:set-platform-session')

Electron main
  └─ session.defaultSession.cookies.set({
       url: platformWebBaseUrl,
       name: 'Admin-Token',
       value: token
     })
     session.defaultSession.cookies.set({
       url: platformWebBaseUrl,
       name: 'dt_user_id',
       value: userId
     })
```

### 5.4 webview 独立会话兜底

部分 Electron 环境下 webview 可能使用独立会话，主进程 Cookie 不一定立刻可见，因此增加兜底：

```text
webview dom-ready
  └─ ensureWebviewAuth()
       ├─ executeJavaScript 检查 document.cookie
       ├─ 缺少 Admin-Token 时写入 document.cookie
       ├─ 同时写入 dt_user_id
       └─ 首次缺少 Cookie 时重新加载当前 Tab
```

这样平台页面会按已登录状态初始化，左侧栏目、用户信息、积分等区域正常展示。

### 5.5 清理 Cookie

preload 已提供：

```text
window.electronAPI.clearPlatformSession({ url })
```

主进程会删除平台域下的：

```text
Admin-Token
dt_user_id
```

当前主要用于退出登录或切换账号时清理平台会话。

---

## 6. 关键流程

### 6.1 打开内置浏览器

```text
用户点击左侧第二个按钮
  └─ ChatWorkbench.externalPageOpen = true
       └─ 渲染 AgentHubWorkspace
            ├─ 读取 platformWebBaseUrl
            ├─ 写入平台 Cookie
            └─ 打开默认 Tab：/#/openAgent
```

### 6.2 点击 Agent

```text
平台页面 window.open(agentUrl)
  └─ Electron main 拦截
       └─ IPC: local-agent:open-external-in-panel
            └─ AgentHubWorkspace.openExternalUrl()
                 ├─ 校验 URL
                 ├─ syncSessionForUrl(agentUrl)
                 └─ pushTab(agentUrl)
                      └─ 新 webview 加载 Agent 对话页
```

### 6.3 切换/关闭/刷新 Tab

```text
切换：activeTabId = tab.id，对应 webview 显示，其他隐藏
关闭：移除 Tab，激活相邻 Tab，全部关闭时补 Agent 广场
刷新：当前 webview.reload()
```

---

## 7. 安全与边界

1. 内置浏览器只接受 `http/https` URL。
2. 非平台同源页面默认不进入内置浏览器。
3. 平台 JWT 只存在于渲染进程 localStorage 与请求头中，不写入本地后端会话文件。
4. 平台 Cookie 仅写入配置的平台 Web 域。
5. 本地 Runtime Token 与平台 JWT 分离，互不替代。
6. 平台页面自身仍需满足平台侧 License、权限、账号状态校验。

---

## 8. 已知限制

1. 平台 Web 地址必须可从本机访问，否则 webview 会显示网络错误。
2. 如果平台页面使用 `X-Frame-Options` 或严格 CSP，webview 不受 iframe 限制，但平台自身跳转逻辑仍需允许内嵌访问。
3. `window.open` 拦截依赖 Electron 主进程；纯浏览器调试模式下无法把新窗口转换为本地 Tab。
4. 平台 publicUrl 与 `platformWebBaseUrl` 主机不一致时，会按 `/#/openagent/*` 规则放行，但仍需保证该地址可达。
5. 平台 Token 过期后，内嵌页面会按平台自身逻辑跳转登录页；桌面重新登录后会重新同步 Cookie。

---

## 9. 涉及文件

| 文件 | 职责 |
| --- | --- |
| `agentforge-desktop-ui/src/pages/workbench/ChatWorkbench.vue` | 第二个导航入口、内置浏览器开关、平台 Web 地址读取 |
| `agentforge-desktop-ui/src/components/AgentHubWorkspace.vue` | 多 Tab、webview、URL 过滤、Cookie 同步兜底 |
| `agentforge-desktop-ui/src/config/platform.js` | 平台接入配置与 Web 根地址 |
| `agentforge-desktop-ui/src/api/client.js` | 本地 Runtime Token、平台 JWT 请求头 |
| `agentforge-desktop-ui/src/components/account/AccountPanel.vue` | 登录后保存平台 JWT |
| `agentforge-desktop-ui/electron/main.mjs` | webview window.open 拦截、平台 Cookie 写入/清理、Runtime Token |
| `agentforge-desktop-ui/electron/preload.cjs` | IPC 安全桥接 |
| `agentforge-desktop-server/src/main/java/.../DesktopTokenFilter.java` | 本地 Runtime Token 校验 |
| `agentforge-desktop-server/src/main/java/.../AccountTokenFilter.java` | 透传平台 JWT |
| `agentforge-desktop-server/src/main/java/.../AccountServiceImpl.java` | 调用 AgentHub SDK 时使用平台 JWT |
| `agentforge-desktop-server/src/main/resources/application.yml` | `platform-base-url`、`platform-web-base-url` 配置 |

---

## 10. 验证方式

```bash
cd agentforge-desktop-ui
npm run build
node --check electron/main.mjs
node --check electron/preload.cjs

cd ../agentforge-desktop-server
mvn -DskipTests compile
```

手工验证：

1. 登录后点击左侧第二个图标，默认展示 Agent 广场。
2. 点击 Agent，确认新增 Tab 而不是刷新当前 Tab。
3. 切换、关闭、刷新 Tab，页面状态符合预期。
4. 内嵌页面左侧栏目、用户信息、积分正常展示，未跳转二次登录。
5. 退出登录后再次登录，内置页面使用新账号登录态。
