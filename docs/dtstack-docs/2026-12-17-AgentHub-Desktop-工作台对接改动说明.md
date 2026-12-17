# AgentHub Desktop 工作台对接改动说明

> 日期：2026-12-17
>
> 仓库：`AgentForge-Desktop`
>
> 范围：`agentforge-desktop-server` 账号模块、`agentforge-desktop-ui` 账号头像展示
>
> 状态：Server 编译、UI 构建均已通过

---

## 1. 改动概览

本次将桌面工作台原先对接 `agentforge-desktop-manage` 的账号能力，替换为对接 AgentHub 的模型网关与账号开放接口。

| 类别 | 改动 |
| --- | --- |
| SDK 依赖 | `agentforge-desktop-backend-sdk` → `dt-ai-chat-sdk` |
| Java 版本 | 8 → 17（AgentHub SDK 依赖 Java 17） |
| 账号模块 | 改用 AgentHub SDK 的 Feign 客户端与契约对象 |
| 账号接口 | `/api/account/*` 保持不变，仅底层数据源切换 |
| 内置模型列表 | 保留 `IAccountService.models()` 链路，改走 AgentHub `/open/v1/desktop/models` |
| 用户头像 | 登录返回 `user.avatar`，工作台账号弹窗与左下角账号芯片展示平台头像 |

### 1.1 改动模块项清单

| 模块项 | 具体改动 | 主要文件 |
| --- | --- | --- |
| 构建依赖 | Java 17；移除 AgentForge Manage SDK，引入 AgentHub SDK | `agentforge-desktop-server/pom.xml` |
| 账号 SDK 工厂 | 四个客户端切换到 `feign/gateway` 下的 AgentHub 客户端 | `modules/account/factory/AccountSdkClients.java` |
| 账号服务 | 登录改传 `GatewayLoginReq`；异常改为 AgentHub `SdkException`；模型列表改走新 SDK | `modules/account/service/impl/AccountServiceImpl.java` |
| 账号接口 | `/api/account/*` 路径与行为保持不变，仅底层数据源切换 | `modules/account/controller/AccountController.java` |
| 账号领域对象 | `UserVo`、`CreditVo`、`ApiKeyVo` 等切换到 AgentHub SDK 契约对象 | `IAccountService.java`、`AccountStatusVo.java`、`AccountSession.java` |
| 内置模型列表 | 保留 `IAccountService.models()` 链路，改走 `/open/v1/desktop/models` | `AccountServiceImpl.models()`、`DesktopConfigStore` |
| 头像后端链路 | 登录返回 `avatar`；相对地址按平台根地址补全；随账号状态返回 | `AccountServiceImpl.login()/normalizeAvatar()`、`AccountSession` |
| 头像前端展示 | 账号弹窗与左下角账号芯片优先显示平台头像，无头像回退昵称首字母 | `AccountPanel.vue`、`ChatWorkbench.vue`、`chat.css` |
| 配置 | 平台开关与 AgentHub 根地址配置 | `application.yml`、`AGENTFORGE_DESKTOP_ACCOUNT_*` |
| 验证 | Server 编译、UI 构建 | `mvn clean compile`、`npm run build` |

---

## 2. 依赖与构建调整

文件：`agentforge-desktop-server/pom.xml`

| 项 | 改动前 | 改动后 |
| --- | --- | --- |
| Java | `1.8` | `17` |
| SDK | `com.agentforge:agentforge-desktop-backend-sdk` | `com.dtstack:dt-ai-chat-sdk:1.3.3-SNAPSHOT` |

说明：

- `dt-ai-chat-sdk` 为 Java 17 产物，桌面 Server 需运行在 Java 17+。
- 构建前需先将 `dt-ai-chat-sdk` 安装到本地 Maven 仓库：

```bash
mvn -pl dt-ai-chat-sdk -am install -DskipTests -Dmaven.test.skip=true
```

---

## 3. 账号模块 SDK 替换

涉及文件：

| 文件 | 改动 |
| --- | --- |
| `modules/account/factory/AccountSdkClients.java` | 改用 AgentHub SDK 客户端 |
| `modules/account/service/impl/AccountServiceImpl.java` | 登录改用 `GatewayLoginReq`，异常与模型列表改走新 SDK |
| `modules/account/service/IAccountService.java` | VO 引用改为 AgentHub SDK |
| `modules/account/service/impl/AccountSession.java` | `UserVo` 引用改为 AgentHub SDK |
| `modules/account/domain/vo/AccountStatusVo.java` | `UserVo` / `CreditVo` 引用改为 AgentHub SDK |
| `modules/account/controller/AccountController.java` | `ApiKeyVo` / `CreditVo` 引用改为 AgentHub SDK，接口路径不变 |

### 3.1 类型映射

| 原类型 | 新类型 |
| --- | --- |
| `com.agentforge.backend.sdk.SdkClientFactory` | `com.dtstack.ai.chat.sdk.SdkClientFactory` |
| `com.agentforge.backend.sdk.SdkException` | `com.dtstack.ai.chat.sdk.SdkException` |
| `IAuthClient` | `IGatewayAuthClient` |
| `ICreditClient` | `IGatewayCreditClient` |
| `IApiKeyClient` | `IGatewayApiKeyClient` |
| `IModelClient` | `IGatewayModelClient` |
| `com.agentforge.backend.sdk.domain.vo.*` | `com.dtstack.ai.chat.sdk.domain.vo.*` |

新客户端包路径：

```text
com.dtstack.ai.chat.sdk.feign.gateway
├── IGatewayAuthClient
├── IGatewayApiKeyClient
├── IGatewayModelClient
└── IGatewayCreditClient
```

### 3.2 登录调用调整

改动前：

```java
authClient().login(username, password)
```

改动后：

```java
authClient().login(new GatewayLoginReq(username, password))
```

`GatewayLoginReq` 位于：

`com.dtstack.ai.chat.sdk.domain.req.GatewayLoginReq`

### 3.3 异常处理

`SdkException` 已改为 AgentHub SDK 顶层异常，并继承 `FeignException`，账号模块可继续使用：

```java
catch (SdkException e) {
    if (e.isUnauthorized()) { ... }
}
```

---

## 4. 账号接口保持不变

`AccountController` 未删除、未改路径，仍提供：

| 方法 | 路径 |
| --- | --- |
| `GET` | `/api/account/config` |
| `GET` | `/api/account/status` |
| `POST` | `/api/account/login` |
| `POST` | `/api/account/logout` |
| `GET` | `/api/account/credit` |
| `GET` | `/api/account/api-key` |
| `POST` | `/api/account/api-key/reset` |
| `POST` | `/api/account/api-key/set` |

底层数据源由 AgentHub `/open/v1/*` 提供：

| 桌面端能力 | AgentHub 接口 |
| --- | --- |
| 登录 | `POST /open/v1/auth/login` |
| Key 查询 | `GET /open/v1/desktop/api-key` |
| Key 重置 | `POST /open/v1/desktop/api-key/reset` |
| 内置模型列表 | `GET /open/v1/desktop/models` |
| 积分查询 | `GET /open/v1/desktop/credit` |

---

## 5. 内置模型列表拉取

保留原有链路，不做接口变更：

```text
IAccountService.models()
  → AccountServiceImpl.models()
  → IGatewayModelClient.models()
  → GET /open/v1/desktop/models
  → GatewayOpenService.models()
  → gateway_model + gateway_channel_model + gateway_channel
```

使用方保持不变：

- `DesktopConfigStore` 继续通过 `accountService.models()` 获取平台内置模型
- 返回字段仍为：`modelId`、`code`、`displayName`、`supportsImage`、`supportsTool`、`free`、`priceLabel`、`tags`

---

## 6. 用户头像对接

### 6.1 后端

AgentHub 登录响应新增：

```json
{
  "token": "...",
  "expiresIn": 604800,
  "user": {
    "id": 1,
    "username": "admin",
    "displayName": "系统管理员",
    "avatar": "https://your-agenthub-host/static/avatar.png"
  }
}
```

桌面 Server 登录时对头像地址做归一化：

| 头像值 | 处理 |
| --- | --- |
| 空 | 返回空字符串 |
| `http://` / `https://` / `data:` | 原样返回 |
| 相对路径 | 拼接平台根地址，例如 `base + /static/avatar.png` |

归一化逻辑位于：

`AccountServiceImpl.normalizeAvatar(base, avatar)`

头像随账号资料保存在 `AccountSession.user`，并通过 `/api/account/login`、`/api/account/status` 返回给渲染进程。

### 6.2 前端

| 文件 | 改动 |
| --- | --- |
| `src/components/account/AccountPanel.vue` | 账号弹窗头像优先显示 `account.user.avatar`，无头像回退昵称首字母 |
| `src/pages/workbench/ChatWorkbench.vue` | 左下角账号芯片优先显示 `platformAccount.user.avatar`，无头像回退昵称首字母 |
| `src/styles/chat.css` | 账号芯片头像图片使用 `object-fit: cover`，保持圆形裁切 |

展示规则：

- 有头像：使用平台账号头像图片
- 无头像：使用昵称首字母 + 渐变背景
- 头像地址为空或加载失败时不影响账号其它信息展示

---

## 7. 配置要求

`agentforge-desktop-server/src/main/resources/application.yml`：

| 配置 | 建议值 |
| --- | --- |
| `agentforge.desktop.account.platform-enabled` | `true` |
| `agentforge.desktop.account.platform-base-url` | AgentHub 服务根地址，例如 `http://127.0.0.1:8999` |

环境变量方式：

```bash
AGENTFORGE_DESKTOP_ACCOUNT_PLATFORM_ENABLED=true
AGENTFORGE_DESKTOP_ACCOUNT_BASE_URL=http://127.0.0.1:8999
```

说明：

- `platform-base-url` 不带 `/open/v1` 或 `/v1`。
- 模型调用使用 `platform-base-url + /v1` + 用户 Key。
- 账号资料、模型列表、积分使用 `platform-base-url + /open/v1/*` + JWT。

---

## 8. 验证结果

| 验证项 | 命令 | 结果 |
| --- | --- | --- |
| Server 编译 | `mvn clean compile -DskipTests -Dspotless.check.skip=true -Dspotless.apply.skip=true` | 通过 |
| UI 构建 | `npm run build` | 通过 |

说明：

- Server 仓库存在历史 Spotless 格式问题，编译验证时跳过 Spotless；本次改动文件本身已按现有风格编写。
- 使用 `dt-ai-chat-sdk` 后，桌面 Server 需使用 Java 17 运行。

---

## 9. 注意事项

1. 桌面端用户 Key 前缀已与 AgentHub 对齐为 `sk-`。
2. 登录后首次初始化积分账户默认 100 积分，由 AgentHub 侧发放。
3. 账号接口路径未变化，渲染进程无需调整 `/api/account/*` 调用。
4. 头像为可选字段；旧账号未配置头像时继续显示昵称首字母。
