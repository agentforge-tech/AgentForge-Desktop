# AgentHub Desktop 本地工作台 Agent 平台资源绑定设计

> 日期：2026-12-17
>
> 范围：AgentHub 平台资源侧表结构、桌面端登录后资源同步、本地 Agent 资源绑定
>
> 目标：登录本地工作台后，自动拉取当前账号的平台资源绑定配置，将知识库、HTTP 插件工具、MCP、关联 Agent 加载到默认本地 Agent

---

## 1. 背景与总体设计

当前本地工作台 Agent 的模型选择、系统提示词、会话记忆等配置存储在本地：

```text
~/.agenthub-desktop/conf/config.json
```

平台侧已有完整的 Agent 资源体系：

- 知识库
- HTTP 插件与插件方法
- MCP 插件与 MCP Server
- 平台 Agent 之间的关联调用

本地 Agent 需要按登录账号自动加载一批平台资源，但不应该把平台模型选择、系统提示词等本地运行时配置写入平台表。

因此平台侧新增一张独立配置表：

```text
ai_desktop_agent_config
```

该表只保存「本地工作台 Agent 绑定了哪些平台资源」，不保存：

- chatModels / defaultModelId
- systemPrompt
- chatMemoryConfig
- sandboxConfig
- permissionRules
- 本地 Skill
- 本地工作区

默认配置标识：

```text
aid = {userId}-default-desktop
```

例如用户 ID 为 `1001`：

```text
1001-default-desktop
```

---

1. 平台表只存资源绑定，不存本地运行时配置。
2. 资源结构与现有沙箱 Agent 配置保持兼容，尽量复用：
   - `knowledgeIds`
   - `skillConfig.plugins`
   - `skillConfig.mcpPlugins`
   - `relAgentConfig.relAgentAids`
3. 本地 Agent 的 aid 不强制改变；平台配置 aid 通过独立字段绑定，避免破坏已有会话归属。
4. 登录后自动同步；同步只覆盖平台资源字段。
5. 本地模型、系统提示词、记忆配置、本地技能和用户自定义内容不被同步覆盖。
6. 资源执行不把平台密钥落盘到本地配置文件。

---

当前沙箱 Coding Agent 的 `agent_config` 结构包含：

```text
systemPrompt
chatModels
chatMemoryConfig
sandboxConfig
knowledgeIds
skillConfig
permissionRules
relAgentConfig
```

本地工作台 Agent 只复用其中的资源部分：

```text
knowledgeIds
skillConfig.plugins
skillConfig.mcpPlugins
relAgentConfig.relAgentAids
```

差异：

| 配置块 | 沙箱 Agent | 本地工作台 Agent |
| --- | --- | --- |
| 模型选择 | 平台配置 | 本地配置 |
| 系统提示词 | 平台配置 | 本地配置 |
| 沙箱实例 | 平台配置 | 不适用 |
| 权限审核规则 | 平台配置 | 本地运行时权限体系 |
| 知识库 | 平台配置 | 平台配置并同步到本地 |
| HTTP 插件 | 平台配置 | 平台配置并同步到本地 |
| MCP | 平台配置 | 平台配置并同步到本地 |
| 关联 Agent | 平台配置 | 平台配置并同步到本地 |

这样可以最大化复用现有资源选择 UI、校验逻辑和运行时装配代码。

---

## 2. 平台配置模型

### 2.1 表结构与资源模型

**表结构**

```sql
CREATE TABLE IF NOT EXISTS `ai_desktop_agent_config` (
  `id`               BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `aid`              VARCHAR(64) NOT NULL COMMENT '桌面 Agent 平台配置唯一标识，默认 {userId}-default-desktop',
  `user_id`          BIGINT NOT NULL COMMENT '所属平台用户 ID',
  `name`             VARCHAR(255) NOT NULL DEFAULT 'AgentHub袋宝' COMMENT '配置名称',
  `description`      VARCHAR(500) DEFAULT '' COMMENT '描述',
  `avatar`           VARCHAR(500) DEFAULT '' COMMENT '头像',
  `agent_config`     LONGTEXT COMMENT '资源绑定 JSON：知识库、HTTP 插件、MCP、关联 Agent',
  `config_version`   BIGINT NOT NULL DEFAULT 1 COMMENT '资源版本号，每次资源变更 +1',
  `status`           VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',
  `is_deleted`       TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否、1是',
  `create_time`      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `modify_time`      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ai_desktop_agent_aid` (`aid`),
  KEY `idx_ai_desktop_agent_user` (`user_id`, `status`, `is_deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='本地工作台 Agent 平台资源绑定配置';
```

**字段说明**

| 字段 | 说明 |
| --- | --- |
| `aid` | 平台配置标识，默认 `{userId}-default-desktop`，全局唯一 |
| `user_id` | 所属平台用户，用于登录后按账号拉取 |
| `name/description/avatar` | 仅用于展示，不参与本地运行时配置合并 |
| `agent_config` | 资源绑定 JSON，结构见下一节 |
| `config_version` | 资源版本号，用于本地增量同步和后续乐观锁 |
| `status` | `DISABLED` 时本地清空资源绑定，但保留本地 Agent |
| `is_deleted` | 逻辑删除 |

**aid 规则**

默认配置：

```text
{userId}-default-desktop
```

约束：

- `userId` 使用平台 `sys_user.id`，不是用户名或邮箱。
- 同一用户默认只初始化一条配置。
- 后续支持多套桌面 Agent 配置时，可扩展为：

```text
{userId}-{configKey}
```

例如：

```text
1001-default-desktop
1001-coding-desktop
1001-research-desktop
```

---

**JSON Schema**

```json
{
  "schemaVersion": 1,
  "knowledgeIds": [1001, 1002],
  "skillConfig": {
    "plugins": [
      {
        "pluginId": 2001,
        "pluginMethodIds": [11, 12]
      }
    ],
    "mcpPlugins": [
      {
        "pluginId": 3001,
        "serverIds": [21, 22]
      }
    ]
  },
  "relAgentConfig": {
    "relAgentAids": ["agent-aid-1", "agent-aid-2"]
  }
}
```

**字段含义**

| 字段 | 对应平台资源 | 说明 |
| --- | --- | --- |
| `knowledgeIds` | 知识库 | 本地 Agent 可检索的知识库 ID 列表 |
| `skillConfig.plugins` | HTTP 插件 | `pluginId` + 选中的 `pluginMethodIds` |
| `skillConfig.mcpPlugins` | MCP | `pluginId` + 选中的 `serverIds` |
| `relAgentConfig.relAgentAids` | 关联 Agent | 允许当前本地 Agent 调用的平台 Agent aid |

**明确禁止写入的字段**

以下字段即使出现在 JSON 中，也不允许同步到本地运行时：

```text
chatModels
chatModel
sandboxConfig
permissionRules
```

同时，平台接口不接受以下本地运行时字段：

```text
modelIds
defaultModelId
systemPrompt
chatMemoryConfig
localSkills
workspaces
```

服务端更新资源时应对这些字段做拒绝或清洗，避免平台表成为本地配置的第二个来源。

---

### 2.2 核心表实现

本章单独描述核心表在平台侧的落地实现，资源结构和本地同步方案见前文章节。

**建表 SQL**

```sql
CREATE TABLE IF NOT EXISTS `ai_desktop_agent_config` (
  `id`               BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `aid`              VARCHAR(64) NOT NULL COMMENT '桌面 Agent 平台配置唯一标识，默认 {userId}-default-desktop',
  `user_id`          BIGINT NOT NULL COMMENT '所属平台用户 ID',
  `name`             VARCHAR(255) NOT NULL DEFAULT 'AgentHub袋宝' COMMENT '配置名称',
  `description`      VARCHAR(500) DEFAULT '' COMMENT '描述',
  `avatar`           VARCHAR(500) DEFAULT '' COMMENT '头像',
  `agent_config`     LONGTEXT COMMENT '资源绑定 JSON：知识库、HTTP 插件、MCP、关联 Agent',
  `config_version`   BIGINT NOT NULL DEFAULT 1 COMMENT '资源版本号，每次资源变更 +1',
  `status`           VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',
  `is_deleted`       TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否、1是',
  `create_time`      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `modify_time`      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ai_desktop_agent_aid` (`aid`),
  KEY `idx_ai_desktop_agent_user` (`user_id`, `status`, `is_deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='本地工作台 Agent 平台资源绑定配置';
```

**Java POJO**

```java
package com.dtstack.knowledge.ai.server.modules.desktop.domain.pojo;

import com.dtstack.knowledge.common.vo.BaseEntity;
import lombok.Data;

@Data
public class AiDesktopAgentConfigPojo extends BaseEntity {
    private Long id;
    private String aid;
    private Long userId;
    private String name;
    private String description;
    private String avatar;
    private String agentConfig;
    private Long configVersion;
    private String status;
    private Integer isDeleted;
}
```

**Mapper**

接口：

```java
@Mapper
public interface AiDesktopAgentConfigMapper {

    AiDesktopAgentConfigPojo selectByAid(@Param("aid") String aid,
                                         @Param("userId") Long userId);

    int insert(AiDesktopAgentConfigPojo pojo);

    int updateAgentConfig(@Param("aid") String aid,
                          @Param("userId") Long userId,
                          @Param("agentConfig") String agentConfig,
                          @Param("expectedVersion") Long expectedVersion);

    int disableByAid(@Param("aid") String aid,
                     @Param("userId") Long userId);
}
```

XML 关键 SQL：

```xml
<select id="selectByAid"
        resultType="com.dtstack.knowledge.ai.server.modules.desktop.domain.pojo.AiDesktopAgentConfigPojo">
    SELECT id, aid, user_id, name, description, avatar, agent_config,
           config_version, status, is_deleted, create_time, modify_time
    FROM ai_desktop_agent_config
    WHERE aid = #{aid}
      AND user_id = #{userId}
      AND is_deleted = 0
    LIMIT 1
</select>

<insert id="insert" useGeneratedKeys="true" keyProperty="id">
    INSERT INTO ai_desktop_agent_config (
        aid, user_id, name, description, avatar, agent_config,
        config_version, status, is_deleted
    ) VALUES (
        #{aid}, #{userId}, #{name}, #{description}, #{avatar}, #{agentConfig},
        1, 'ACTIVE', 0
    )
</insert>

<update id="updateAgentConfig">
    UPDATE ai_desktop_agent_config
    SET agent_config = #{agentConfig},
        config_version = config_version + 1,
        modify_time = NOW()
    WHERE aid = #{aid}
      AND user_id = #{userId}
      AND is_deleted = 0
      <if test="expectedVersion != null">
          AND config_version = #{expectedVersion}
      </if>
</update>

<update id="disableByAid">
    UPDATE ai_desktop_agent_config
    SET status = 'DISABLED',
        config_version = config_version + 1,
        modify_time = NOW()
    WHERE aid = #{aid}
      AND user_id = #{userId}
      AND is_deleted = 0
</update>
```

**Service**

```java
public interface IAiDesktopAgentConfigService {

    DesktopAgentConfigVo getOrCreateDefault(Long userId);

    DesktopAgentConfigVo updateResources(Long userId, DesktopAgentConfigUpdateReq req);

    void disableDefault(Long userId);
}
```

默认配置创建逻辑：

```text
getOrCreateDefault(userId)
  ├─ aid = userId + "-default-desktop"
  ├─ selectByAid(aid, userId)
  ├─ 存在：解析 agent_config 返回
  └─ 不存在：
       ├─ 构造空资源配置
       ├─ insert
       └─ 捕获唯一键冲突后重新 select，保证并发幂等
```

更新逻辑：

```text
updateResources(userId, req)
  ├─ aid = userId + "-default-desktop"
  ├─ 校验 agent_config JSON
  ├─ 清洗禁止字段（chatModels/systemPrompt/chatMemoryConfig/sandboxConfig/permissionRules）
  ├─ 校验知识库、插件、MCP、关联 Agent 可见性
  ├─ updateAgentConfig(aid, userId, json, expectedVersion)
  ├─ rows == 0：
  │    ├─ expectedVersion 不为空 → 版本冲突
  │    └─ expectedVersion 为空 → 配置不存在
  └─ 返回最新配置
```

默认空资源配置：

```json
{
  "schemaVersion": 1,
  "knowledgeIds": [],
  "skillConfig": {
    "plugins": [],
    "mcpPlugins": []
  },
  "relAgentConfig": {
    "relAgentAids": []
  }
}
```

**VO 与请求对象**

```java
@Data
public class DesktopAgentConfigVo {
    private Long id;
    private String aid;
    private Long userId;
    private String name;
    private String description;
    private String avatar;
    private Long configVersion;
    private String status;
    private DesktopAgentResourceConfigVo agentConfig;
    private Date createTime;
    private Date modifyTime;
}
```

```java
@Data
public class DesktopAgentConfigUpdateReq {
    private Long expectedVersion;
    private DesktopAgentResourceConfigVo agentConfig;
}
```

`agent_config` 字段以 LONGTEXT 存储，对前端和 SDK 返回结构化对象，避免客户端重复解析字符串。

**Controller**

```java
@RestController
@RequestMapping("/open/v1/desktop/agent-config")
public class OpenDesktopAgentConfigController {

    @Autowired
    private IAiDesktopAgentConfigService desktopAgentConfigService;

    @GetMapping
    public ResponseResult<DesktopAgentConfigVo> get() {
        Long userId = UserContextHolder.getUserId();
        return ResponseResult.success(desktopAgentConfigService.getOrCreateDefault(userId));
    }

    @PutMapping
    public ResponseResult<DesktopAgentConfigVo> update(
            @RequestBody DesktopAgentConfigUpdateReq req) {
        Long userId = UserContextHolder.getUserId();
        return ResponseResult.success(desktopAgentConfigService.updateResources(userId, req));
    }
}
```

**校验实现要点**

- `userId` 只从 `UserContextHolder` 获取。
- `aid` 由服务端根据 `userId` 生成，不接受前端指定。
- `agent_config` 入库前统一去除禁止字段。
- 知识库 ID 使用知识库服务校验存在性和用户可见性。
- 插件与插件方法使用插件服务校验。
- MCP 使用 MCP 插件服务校验。
- 关联 Agent 使用 Agent 服务校验发布状态与访问权限。
- JSON 大小限制建议 64 KB。
- 所有 ID 列表去重并保持稳定顺序。

**并发与幂等**

- `uk_ai_desktop_agent_aid` 保证同一 aid 唯一。
- 首次 GET 并发创建时捕获 `DuplicateKeyException`，重新查询即可。
- 更新使用 `config_version` 乐观锁。
- 预期版本冲突返回业务码 409，提示客户端重新拉取。
- `config_version` 每次资源变更和禁用操作都递增。

**单元测试建议**

1. 首次 GET 自动创建默认配置。
2. 连续 GET 不重复创建。
3. PUT 更新后 `config_version` 加 1。
4. 写入禁止字段时被清洗或拒绝。
5. 携带错误 `expectedVersion` 返回版本冲突。
6. 跨用户 aid 不可查询、不可更新。
7. DISABLED 后本地同步按空资源处理。
8. 关联 Agent 无权限时更新失败。

## 3. 平台接口与 SDK

### 3.1 平台 API 与配置 SDK

**查询当前用户默认配置**

```http
GET /open/v1/desktop/agent-config
Authorization: Bearer {平台 JWT}
```

行为：

1. 根据当前登录用户计算默认 aid：`{userId}-default-desktop`。
2. 查询 `ai_desktop_agent_config`。
3. 不存在时自动创建一条空资源配置。
4. 返回配置详情。

响应示例：

```json
{
  "code": 200,
  "data": {
    "id": 1,
    "aid": "1001-default-desktop",
    "userId": 1001,
    "name": "AgentHub袋宝",
    "description": "",
    "avatar": "",
    "configVersion": 3,
    "status": "ACTIVE",
    "agentConfig": {
      "schemaVersion": 1,
      "knowledgeIds": [1001],
      "skillConfig": {
        "plugins": [],
        "mcpPlugins": []
      },
      "relAgentConfig": {
        "relAgentAids": []
      }
    },
    "modifyTime": "2026-12-17 23:00:00"
  }
}
```

**全量更新资源绑定**

```http
PUT /open/v1/desktop/agent-config
Authorization: Bearer {平台 JWT}
Content-Type: application/json
```

请求：

```json
{
  "expectedVersion": 3,
  "agentConfig": {
    "schemaVersion": 1,
    "knowledgeIds": [1001, 1002],
    "skillConfig": {
      "plugins": [
        { "pluginId": 2001, "pluginMethodIds": [11] }
      ],
      "mcpPlugins": [
        { "pluginId": 3001, "serverIds": [21] }
      ]
    },
    "relAgentConfig": {
      "relAgentAids": ["agent-aid-1"]
    }
  }
}
```

行为：

- 校验 JSON 结构。
- 过滤禁止字段。
- 校验资源存在性与当前用户可见性。
- `config_version = config_version + 1`。
- 返回最新配置。

**后续可选细分接口**

为便于后续沙箱式快捷配置 UI，可拆分为：

```http
PUT /open/v1/desktop/agent-config/knowledge
PUT /open/v1/desktop/agent-config/skill
PUT /open/v1/desktop/agent-config/rel-agent
```

P0 阶段使用全量更新即可。

---

在 `dt-ai-chat-sdk` 增加桌面 Agent 配置客户端：

```text
com.dtstack.ai.chat.sdk.feign.gateway.IGatewayDesktopAgentClient
```

方法：

```java
DesktopAgentConfigVo getDesktopAgentConfig();

DesktopAgentConfigVo updateDesktopAgentConfig(DesktopAgentConfigUpdateReq req);
```

领域对象：

```text
DesktopAgentConfigVo
DesktopAgentResourceConfigVo
DesktopAgentSkillConfigVo
DesktopAgentPluginBindingVo
DesktopAgentMcpBindingVo
DesktopAgentRelAgentConfigVo
DesktopAgentConfigUpdateReq
```

资源 JSON 字段与平台 `AgentHub` 现有对象保持同名，便于前端和本机运行时复用解析逻辑。

---

### 3.2 能力 SDK 与本地 Tool

**总体结论**

本地工作台不建议只拿到原始资源配置后在本地自行直连平台资源。推荐拆成三层：

```text
平台配置 SDK
  └─ 同步资源 ID（知识库、插件、MCP、关联 Agent）

平台能力 SDK
  └─ 按资源 ID 执行平台能力（检索、插件调用、MCP 调用、关联 Agent 对话）

本地 Tool 适配器
  └─ 将能力 SDK 包装成 AgentForge 可注册的 Tool
```

原因：

- 原始配置只包含资源绑定关系，不包含插件密钥、MCP 凭证等执行信息。
- 平台现有的沙箱资源执行依赖内部服务：
  - `KnowledgesTool`
  - `SkillConfig` / 插件工具
  - `McpAgentToolLoader`
  - `RelAgentsTool`
- 这些能力依赖当前登录用户和平台权限校验，不适合在本地复刻。
- 本地直接读原始配置再直接访问平台资源，容易绕过平台权限与审计。

**配置 SDK**

配置 SDK 负责资源 ID 同步，沿用第 3.1 节的 `ai_desktop_agent_config` 接口：

```text
IGatewayDesktopAgentClient
  ├─ getDesktopAgentConfig()
  └─ updateDesktopAgentConfig()
```

返回内容只用于：

- 本地展示已绑定资源
- 写入 `platformAgentBinding`
- 构建会话级资源快照

配置 SDK 不承担资源执行职责。

**能力 SDK**

建议新增桌面资源执行客户端，不要复用沙箱实例接口。

```text
IDesktopKnowledgeClient
  ├─ searchKnowledgeDocuments(knowledgeId, question)
  └─ queryDocumentsDetail(knowledgeId, documentId)
```

```text
IDesktopPluginClient
  ├─ listPluginTools(pluginId, pluginMethodIds)
  └─ invokePluginMethod(pluginId, methodId, arguments)
```

```text
IDesktopMcpClient
  ├─ listMcpTools(pluginId, serverIds)
  └─ callMcpTool(pluginId, serverId, toolName, arguments)
```

```text
IDesktopAgentClient
  ├─ getAgentDetail(aid)
  └─ talkWithAgent(aid, message)
```

P0 阶段也可以先提供一个聚合客户端：

```text
IGatewayDesktopResourceClient
```

后续按资源类型拆分，避免单接口职责过重。

**平台开放接口**

建议在平台侧新增：

```text
GET  /open/v1/desktop/resources/knowledge/search
GET  /open/v1/desktop/resources/knowledge/document
POST /open/v1/desktop/resources/plugin/invoke
GET  /open/v1/desktop/resources/mcp/tools
POST /open/v1/desktop/resources/mcp/call
GET  /open/v1/desktop/resources/agent/detail
POST /open/v1/desktop/resources/agent/talk
```

统一要求：

- `Authorization: Bearer {平台 JWT}`
- 服务端从 JWT 解析 `userId`，不接受前端传入用户 ID
- 每次调用重新校验资源是否属于当前用户或已授权
- 插件、MCP 的密钥和配置只在平台侧解析
- 关联 Agent 调用需再次校验目标 Agent 可访问性
- 返回结果做大小限制，避免大文档直接灌入本地上下文

平台侧实现可直接复用现有内部服务：

- 知识库：`KnowledgeTool` / 知识库文档服务
- HTTP 插件：现有插件工具执行器
- MCP：`McpAgentToolLoader` 或 MCP 调用服务
- 关联 Agent：`OpenAgentApiService.chatFromInnerAgent`

但对外只暴露桌面资源接口，不暴露内部 Service。

**本地 Tool 适配器**

SDK 不直接依赖 AgentForge Tool API。Tool 包装放在本地 `agentforge-desktop-server`：

```text
PlatformResourceToolProvider
  ├─ buildKnowledgeTools(binding)
  ├─ buildPluginTools(binding)
  ├─ buildMcpTools(binding)
  └─ buildRelatedAgentTools(binding)
```

生成的 Tool 建议：

```text
platform_knowledge_search
platform_plugin_{pluginId}_{methodId}
platform_mcp_{pluginId}_{serverId}_{toolName}
platform_agent_detail
platform_agent_talk
```

职责：

- 读取本地 `platformAgentBinding`
- 调能力 SDK 获取工具元数据
- 按当前会话动态注册 Tool
- 统一超时、重试、异常和权限失效处理
- 单个资源不可用时只降级该工具，不阻塞整个会话
- 工具名称做平台资源命名空间隔离，避免和本地工具冲突

**不建议的方式**

| 方式 | 问题 |
| --- | --- |
| 本地直接读取平台数据库 | 越权、部署不可行、破坏平台边界 |
| 本地直接调用沙箱 `/api/sandbox/**` | 依赖沙箱实例和沙箱上下文，本地不存在对应实例 |
| 只同步原始配置并在本地自行解析凭证 | 插件和 MCP 凭证不应下发本地 |
| 把 SDK 与 AgentForge Tool 强耦合 | SDK 失去通用性，难以被其他客户端复用 |

可以复用：

- `agent_config` 的资源 JSON 结构
- 沙箱工作台的资源选择组件与选择 API
- 平台内部的知识库、插件、MCP、关联 Agent 服务

不建议复用：

- 沙箱实例级接口
- 平台内部数据库直连
- 未经过权限校验的原始资源配置

**凭证与任务上下文**

交互会话：

- 聊天请求头已携带平台 JWT
- 启动会话时创建任务级 `PlatformResourceContext`
- Tool 调用能力 SDK 时使用任务上下文中的 JWT
- JWT 不落盘到 config.json、SQLite 或日志

定时任务：

- 没有实时用户 JWT
- 后续单独设计用户 API Key 或服务凭证
- P0 阶段定时任务不加载需要平台 JWT 的云端资源

**推荐实施顺序**

1. 配置 SDK：登录后同步资源 ID。
2. 能力 SDK：先实现知识库检索和关联 Agent 对话。
3. 本地 `PlatformResourceToolProvider`：注册知识库 Tool 和关联 Agent Tool。
4. 接入 HTTP 插件能力。
5. 接入 MCP 能力。
6. 平台 UI 增加本地工作台资源选择面板，写入 `ai_desktop_agent_config`。

### 3.3 实现边界与维护职责

**结论：平台负责资源能力与契约，本地工作台负责 AgentForge Tool 适配，不重复实现资源业务。**

平台侧维护：

- `ai_desktop_agent_config` 表结构与读写接口
- 资源权限校验
- 知识库检索、HTTP 插件调用、MCP 代理调用、关联 Agent 调用
- 资源能力 SDK
- Tool 描述（名称、描述、参数 Schema、资源定位）
- 资源失效判断与错误语义

本地工作台维护：

- 登录后的资源配置同步
- `platformAgentBinding` 合并
- `PlatformResourceToolAssembler`
- `AbstractPlatformTool` 与各资源 Tool 实现
- Tool 到 AgentForge `ToolSpecification` / `ToolExecutor` 的映射
- Tool 注册、生命周期、系统提示词注入
- 本地限流、降级和错误展示

不放在平台侧：

- AgentForge 的 Tool 接口实现
- 本地会话、工作区、模型选择
- 本地 Tool 编排与提示词组装

不放在本地侧：

- 知识库检索逻辑
- HTTP 插件协议与鉴权
- MCP 协议与 Server 凭证
- 关联 Agent 调用权限
- 资源可见性校验

**Tool 描述应由平台作为唯一来源。** 平台返回资源 Tool 描述，本地只做适配：

```json
{
  "toolName": "platform_plugin_2001_11",
  "displayName": "查询订单",
  "description": "根据订单号查询订单详情",
  "kind": "PLUGIN",
  "resourceId": 2001,
  "action": "invoke",
  "methodId": 11,
  "inputSchema": {
    "type": "object",
    "properties": {
      "orderNo": { "type": "string" }
    },
    "required": ["orderNo"]
  }
}
```

建议 SDK 提供：

```text
IDesktopResourceToolClient
  └─ listToolDescriptors(platformAgentBinding)
```

平台实现：

```text
DesktopResourceToolDescriptorService
  ├─ 知识库 → 检索工具描述
  ├─ 插件 → 每个插件方法一个 Tool 描述
  ├─ MCP → 每个 MCP Tool 一个 Tool 描述
  └─ 关联 Agent → 详情/对话 Tool 描述
```

本地实现：

```text
PlatformResourceToolAssembler
  ├─ 获取 Tool 描述
  ├─ 按资源类型选择对应 Tool 类
  ├─ 构建 ToolSpecification
  └─ 绑定 ToolExecutor
```

这样：

- 云端和本地 Tool 名称、描述、参数 Schema 保持一致。
- 平台新增或调整工具时，本地无需跟着改业务逻辑。
- 本地 Tool 类只负责适配 AgentForge，不复制平台能力。
- 沙箱工作台与本地工作台可共用同一份平台 Tool 描述和底层能力服务。

**P0 过渡方案：** 如果平台暂时不提供 Tool 描述接口，本地可先从现有资源配置和详情接口临时构建 Tool，但该逻辑应标记为过渡实现，P1 收敛到平台 `DesktopResourceToolDescriptorService`，避免长期形成两套 Tool 描述维护。

**依赖方向：**

```text
dt-ai-chat-server  →  dt-ai-chat-sdk
AgentForge Desktop →  dt-ai-chat-sdk
```

平台不依赖 AgentForge Desktop，本地不依赖平台内部 Service。SDK 是唯一契约层。

**测试职责：**

| 范围 | 负责方 | 测试重点 |
| --- | --- | --- |
| 资源权限、检索、插件、MCP、Agent 调用 | 平台 | 能力正确性、越权、资源失效 |
| SDK 契约 | SDK | 请求路径、字段兼容、异常码 |
| Tool 描述生成 | 平台 | 名称、Schema、资源定位正确 |
| Tool 适配与注册 | 本地 | ToolSpecification 映射、上下文、降级 |

### 3.4 本地工作台对接方案

本节描述本地工作台从登录、同步配置到把资源装配成 Agent Tool 的完整对接方式。

**对接总览**

```text
AgentForge Desktop
  ├─ 平台配置同步
  │    └─ IGatewayDesktopAgentClient
  │         └─ /open/v1/desktop/agent-config
  ├─ Tool 描述获取
  │    └─ IDesktopResourceToolClient
  │         └─ /open/v1/desktop/resources/tools/describe
  └─ Tool 能力调用
       ├─ IDesktopKnowledgeClient
       ├─ IDesktopPluginClient
       ├─ IDesktopMcpClient
       └─ IDesktopAgentClient
            └─ /open/v1/desktop/resources/*
```

平台返回配置和 Tool 描述，本地负责装配成 AgentForge Tool，Tool 执行时继续调用平台能力接口。

**平台接口清单**

| 接口 | 用途 | 调用方 |
| --- | --- | --- |
| `GET /open/v1/desktop/agent-config` | 获取当前用户默认资源配置 | 配置同步 |
| `PUT /open/v1/desktop/agent-config` | 更新资源配置 | 平台 UI / 管理端 |
| `POST /open/v1/desktop/resources/tools/describe` | 获取当前资源绑定对应的 Tool 描述 | 本地装配 |
| `GET /open/v1/desktop/resources/knowledge/search` | 知识库检索 | Knowledge Tool |
| `GET /open/v1/desktop/resources/knowledge/document` | 文档详情 | Knowledge Tool |
| `POST /open/v1/desktop/resources/plugin/invoke` | 调用 HTTP 插件方法 | Plugin Tool |
| `GET /open/v1/desktop/resources/mcp/tools` | 获取 MCP Tool 列表 | MCP Tool 装配 |
| `POST /open/v1/desktop/resources/mcp/call` | 调用 MCP Tool | MCP Tool |
| `GET /open/v1/desktop/resources/agent/detail` | 获取关联 Agent 详情 | Agent Detail Tool |
| `POST /open/v1/desktop/resources/agent/talk` | 调用关联 Agent | Agent Talk Tool |

所有接口统一：

- `Authorization: Bearer {平台 JWT}`
- 服务端从 JWT 取 `userId`
- 返回统一 `ResponseResult`
- 资源不存在、无权限、已停用时返回明确业务错误码

**SDK 客户端清单**

```text
com.dtstack.ai.chat.sdk.feign.gateway
├─ IGatewayDesktopAgentClient        // 配置同步
├─ IDesktopResourceToolClient        // Tool 描述
├─ IDesktopKnowledgeClient           // 知识库能力
├─ IDesktopPluginClient              // HTTP 插件能力
├─ IDesktopMcpClient                 // MCP 能力
└─ IDesktopAgentClient               // 关联 Agent 能力
```

SDK 只提供 HTTP 契约和 DTO，不依赖 AgentForge Tool 体系。

**本地模块清单**

```text
agentforge-desktop-server
└─ modules/platform
     ├─ sync/PlatformAgentConfigSyncService
     ├─ tool/PlatformResourceToolAssembler
     ├─ tool/PlatformToolContext
     ├─ tool/AbstractPlatformTool
     ├─ tool/knowledge/PlatformKnowledgeSearchTool
     ├─ tool/plugin/PlatformPluginMethodTool
     ├─ tool/mcp/PlatformMcpTool
     └─ tool/agent/PlatformRelatedAgentDetailTool
          PlatformRelatedAgentTalkTool
```

**登录后同步**

```text
AccountPanel 登录成功
  └─ ChatWorkbench 触发本地接口
       └─ POST /api/desktop-agent/sync
            └─ PlatformAgentConfigSyncService
                 └─ IGatewayDesktopAgentClient.getDesktopAgentConfig()
                      └─ 写入 Agent.platformAgentBinding
```

同步只更新资源绑定字段，不修改本地模型、系统提示词、记忆和本地 Skill。

**Agent 创建时装配 Tool**

在 AgentForge 的 Agent 构建入口中，把平台 Tool 和本地 Tool 合并：

```java
Map<ToolSpecification, ToolExecutor> tools =
        new LinkedHashMap<>(localToolSpecificationMap);

tools.putAll(
        platformResourceToolAssembler.assemble(agent, platformToolContext));

HarnessAgent.builder()
        .additionalTools(tools)
        .agentName(agent.name)
        .systemPrompt(systemPrompt.toString())
        .chatModel(chatModel)
        .streamingChatModel(streamingChatModel)
        .build();
```

`PlatformResourceToolAssembler` 内部：

```text
读取 agent.platformAgentBinding
  └─ IDesktopResourceToolClient.listToolDescriptors(binding)
       ├─ KNOWLEDGE → PlatformKnowledgeSearchTool
       ├─ PLUGIN    → PlatformPluginMethodTool
       ├─ MCP       → PlatformMcpTool
       └─ AGENT     → PlatformRelatedAgentDetailTool
                      PlatformRelatedAgentTalkTool
  └─ 转换为 Map<ToolSpecification, ToolExecutor>
```

**Tool 实现方式**

每个资源类型独立 Tool，Tool 内部直接调用对应 SDK：

```java
public class PlatformPluginMethodTool extends AbstractPlatformTool {

    private final IDesktopPluginClient pluginClient;
    private final Long pluginId;
    private final Long methodId;
    private final ToolSpecification specification;

    @Override
    public ToolSpecification specification() {
        return specification;
    }

    @Override
    protected String doExecute(
            PlatformToolContext context, Map<String, Object> arguments) {
        return pluginClient.invoke(
                pluginId, methodId, arguments, context.userId());
    }
}
```

不实现统一 `platform_resource_call`，也不在 Tool 内写资源类型分发。

**Tool 上下文**

```java
public final class PlatformToolContext {
    private final Long userId;
    private final String token;
    private final String sessionId;
    private final String configAid;
    private final Long configVersion;
}
```

来源：

- `userId`：本地账号状态
- `token`：当前聊天请求携带的平台 JWT
- `sessionId`：本地会话 ID
- `configAid` / `configVersion`：当前资源快照

约束：

- 任务级创建，任务结束后释放
- 不写配置文件
- 不写日志
- 定时任务需要单独凭证方案

**Tool 描述约定**

`/open/v1/desktop/resources/tools/describe` 返回：

```json
[
  {
    "toolName": "platform_mcp_3001_21_query",
    "description": "查询订单状态",
    "kind": "MCP",
    "resourceId": 3001,
    "serverId": 21,
    "toolKey": "query",
    "inputSchema": {
      "type": "object",
      "properties": {
        "orderNo": { "type": "string" }
      },
      "required": ["orderNo"]
    }
  }
]
```

本地只做 `inputSchema → ToolSpecification` 映射和资源类型到 Tool 类的映射。

**缓存与失效**

- 资源配置按 `configVersion` 缓存。
- Tool 描述按 `userId + configAid + configVersion` 缓存。
- 版本变化后重新拉取。
- Tool 执行失败不等于描述失效，只有资源明确删除或停用时清空对应描述。
- MCP Tool 列表允许设置较短 TTL，避免 Server 端工具变更长期不生效。

**不采用的对接方式**

- 不复用 `/api/sandbox/**` 实例接口。
- 不在本地直连平台数据库。
- 不在本地保存插件、MCP 凭证。
- 不在平台实现 AgentForge Tool。
- 不在本地重复实现知识检索、插件协议、MCP 协议和权限校验。

### 3.5 核心方法实现

**平台：Tool 描述生成**

```java
public interface IDesktopResourceToolDescriptorService {
    List<DesktopToolDescriptorVo> describe(Long userId);
}
```

```java
@Service
public class DesktopResourceToolDescriptorServiceImpl
        implements IDesktopResourceToolDescriptorService {

    private final IAiDesktopAgentConfigService configService;
    private final IDesktopKnowledgeToolDescriber knowledgeDescriber;
    private final IDesktopPluginToolDescriber pluginDescriber;
    private final IDesktopMcpToolDescriber mcpDescriber;
    private final IDesktopAgentToolDescriber agentDescriber;

    @Override
    public List<DesktopToolDescriptorVo> describe(Long userId) {
        DesktopAgentConfigVo config = configService.getOrCreateDefault(userId);
        DesktopAgentResourceConfigVo resource = config.getAgentConfig();
        if (resource == null) {
            return Collections.emptyList();
        }

        List<DesktopToolDescriptorVo> result = new ArrayList<DesktopToolDescriptorVo>();
        result.addAll(knowledgeDescriber.describe(userId, resource.getKnowledgeIds()));
        result.addAll(pluginDescriber.describe(userId, resource.getSkillConfig()));
        result.addAll(mcpDescriber.describe(userId, resource.getSkillConfig()));
        result.addAll(agentDescriber.describe(userId, resource.getRelAgentConfig()));
        return result;
    }
}
```

每个 Describer 只负责一种资源，输出统一描述：

```java
@Data
public class DesktopToolDescriptorVo {
    private String toolName;
    private String description;
    private String kind;          // KNOWLEDGE / PLUGIN / MCP / AGENT
    private Long resourceId;
    private Long methodId;
    private Long serverId;
    private String toolKey;
    private Map<String, Object> inputSchema;
}
```

**平台：能力调用**

以 HTTP 插件为例：

```java
@RestController
@RequestMapping("/open/v1/desktop/resources")
public class OpenDesktopResourceController {

    @PostMapping("/plugin/invoke")
    public ResponseResult<DesktopPluginInvokeResultVo> invokePlugin(
            @RequestBody DesktopPluginInvokeReq req) {
        Long userId = UserContextHolder.getUserId();
        return ResponseResult.success(
                desktopResourceService.invokePlugin(userId, req));
    }
}
```

```java
public DesktopPluginInvokeResultVo invokePlugin(
        Long userId, DesktopPluginInvokeReq req) {

    // 1. 校验插件与方法属于当前用户且已启用
    validatePluginResource(userId, req.getPluginId(), req.getMethodId());

    // 2. 复用平台插件执行器，密钥只在平台侧使用
    String result = pluginExecutor.invoke(
            req.getPluginId(), req.getMethodId(), req.getArguments());

    // 3. 响应大小限制
    return DesktopPluginInvokeResultVo.of(limit(result));
}
```

知识库、MCP、关联 Agent 同理，分别调用平台内部已有服务，不做本地业务实现。

**本地：登录后同步资源**

```java
@Service
public class PlatformAgentConfigSyncService {

    private final IGatewayDesktopAgentClient configClient;
    private final DesktopConfigStore configStore;

    public void sync(Long userId, String token) {
        DesktopAgentConfigVo remote =
                configClient.getDesktopAgentConfig();

        AgentConfig agent = configStore.findDefaultAgent()
                .orElseGet(() -> createDefaultAgent(userId));

        PlatformAgentBinding binding = new PlatformAgentBinding();
        binding.setSource("AGENTHUB");
        binding.setConfigAid(remote.getAid());
        binding.setConfigVersion(remote.getConfigVersion());
        binding.setKnowledgeIds(remote.getAgentConfig().getKnowledgeIds());
        binding.setPlugins(remote.getAgentConfig().getSkillConfig().getPlugins());
        binding.setMcpPlugins(remote.getAgentConfig().getSkillConfig().getMcpPlugins());
        binding.setRelAgentAids(remote.getAgentConfig().getRelAgentConfig().getRelAgentAids());
        binding.setSyncedAt(now());

        agent.setPlatformAgentBinding(binding);
        configStore.save(agent);
    }
}
```

同步不修改：

```text
agent.agentConfig.chatModel
agent.agentConfig.systemPrompt
agent.agentConfig.chatMemoryConfig
本地 Skill
工作区
```

**本地：Tool 装配**

```java
@Service
public class PlatformResourceToolAssembler {

    private final IDesktopResourceToolClient descriptorClient;
    private final Map<PlatformResourceKind, PlatformToolFactory> factories;

    public Map<ToolSpecification, ToolExecutor> assemble(
            AgentConfig agent, PlatformToolContext context) {

        PlatformAgentBinding binding = agent.getPlatformAgentBinding();
        if (binding == null) {
            return Collections.emptyMap();
        }

        List<DesktopToolDescriptorVo> descriptors =
                descriptorClient.listToolDescriptors(
                        context.getToken(), binding);

        Map<ToolSpecification, ToolExecutor> tools =
                new LinkedHashMap<ToolSpecification, ToolExecutor>();

        for (DesktopToolDescriptorVo descriptor : descriptors) {
            PlatformResourceKind kind =
                    PlatformResourceKind.valueOf(descriptor.getKind());
            PlatformToolFactory factory = factories.get(kind);
            if (factory == null) {
                continue;
            }

            PlatformTool tool = factory.create(descriptor, context);
            tools.put(tool.specification(), tool);
        }
        return tools;
    }
}
```

**本地：Tool 抽象**

```java
public interface PlatformTool extends ToolExecutor {
    ToolSpecification specification();
}
```

```java
public abstract class AbstractPlatformTool implements PlatformTool {

    protected final PlatformToolContext context;
    private final ObjectMapper objectMapper;

    protected AbstractPlatformTool(
            PlatformToolContext context, ObjectMapper objectMapper) {
        this.context = context;
        this.objectMapper = objectMapper;
    }

    @Override
    public final String execute(ToolExecutionRequest request, Object memoryId) {
        try {
            Map<String, Object> arguments =
                    objectMapper.readValue(
                            request.arguments(),
                            new TypeReference<Map<String, Object>>() {});
            return doExecute(arguments);
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "参数解析失败: " + e.getMessage(), e);
        }
    }

    protected abstract String doExecute(Map<String, Object> arguments);
}
```

**本地：HTTP 插件 Tool**

```java
public class PlatformPluginMethodTool extends AbstractPlatformTool {

    private final IDesktopPluginClient pluginClient;
    private final PlatformToolDescriptorVo descriptor;
    private final ToolSpecification specification;

    public PlatformPluginMethodTool(
            PlatformToolContext context,
            ObjectMapper objectMapper,
            IDesktopPluginClient pluginClient,
            PlatformToolDescriptorVo descriptor) {
        super(context, objectMapper);
        this.pluginClient = pluginClient;
        this.descriptor = descriptor;
        this.specification = ToolSpecification.builder()
                .name(descriptor.getToolName())
                .description(descriptor.getDescription())
                .parameters(ToolParameters.from(descriptor.getInputSchema()))
                .build();
    }

    @Override
    public ToolSpecification specification() {
        return specification;
    }

    @Override
    protected String doExecute(Map<String, Object> arguments) {
        return pluginClient.invoke(
                descriptor.getResourceId(),
                descriptor.getMethodId(),
                arguments,
                context.getUserId());
    }
}
```

知识库、MCP、关联 Agent 分别对应独立 Tool 类，内部调用各自 SDK，不做统一分发。

**本地：Agent 运行时合并**

```java
Map<ToolSpecification, ToolExecutor> tools =
        new LinkedHashMap<ToolSpecification, ToolExecutor>(
                LocalToolFactory.buildLocalToolsWithThought(localToolBeans, true));

PlatformToolContext platformContext = PlatformToolContext.of(
        agent,
        currentUserId,
        currentToken,
        sessionId);

tools.putAll(platformResourceToolAssembler.assemble(agent, platformContext));

HarnessAgent.builder()
        .runtime(runtime)
        .additionalTools(tools)
        .agentName(agent.name)
        .systemPrompt(systemPrompt.toString())
        .chatModel(chatModel)
        .streamingChatModel(streamingChatModel)
        .build();
```

关键点：

- 每个资源类型有独立 Tool 类。
- Tool 内部直接调用对应平台 SDK。
- 不实现统一资源分发器。
- 平台负责 Tool 描述和能力执行。
- 本地只负责描述到 AgentForge Tool 的映射、生命周期和降级。

### 3.6 Tool 实现风格：注解优先 + 动态描述补充

检查 AgentForge `LocalToolFactory` 后确认：

```java
Method[] methods = objectWithTool.getClass().getDeclaredMethods();
if (method.isAnnotationPresent(Tool.class)) {
    ToolSpecification spec = ToolSpecifications.toolSpecificationFrom(method);
    ...
}
```

因此：

- `@Tool` 注解只扫描具体类自己的声明方法。
- 注解上的名称、描述、参数是静态的。
- 无法通过 JDK Proxy 动态生成每个插件方法/MCP Tool 的注解。

**结论：采用混合实现，优先注解写法。**

适合注解写法的资源：

- 知识库
- 关联 Agent

因为这两个资源的工具数量和语义相对固定。

```java
public final class PlatformKnowledgeTool {

    private final IDesktopKnowledgeClient client;
    private final PlatformToolContext context;
    private final Set<Long> allowedKnowledgeIds;

    public PlatformKnowledgeTool(
            IDesktopKnowledgeClient client,
            PlatformToolContext context,
            List<Long> allowedKnowledgeIds) {
        this.client = client;
        this.context = context;
        this.allowedKnowledgeIds = new HashSet<Long>(allowedKnowledgeIds);
    }

    @Tool(
        name = "platform_knowledge_search",
        value = "搜索当前 Agent 已绑定的知识库文档，返回相关文档片段和引用信息。")
    public String searchKnowledgeDocuments(
            @P(value = "知识库 ID，必须从允许列表中选择", required = true)
            Long knowledgeId,
            @P(value = "搜索问题或关键词", required = true)
            String question) {

        if (!allowedKnowledgeIds.contains(knowledgeId)) {
            throw new IllegalArgumentException("知识库未绑定: " + knowledgeId);
        }
        return client.search(knowledgeId, question, context.getUserId());
    }
}
```

```java
public final class PlatformRelatedAgentTool {

    private final IDesktopAgentClient client;
    private final PlatformToolContext context;
    private final Set<String> allowedAids;

    @Tool(name = "platform_agent_talk", value = "把问题转交给指定的关联 Agent 并返回回答。")
    public String talkWithAgent(
            @P(value = "关联 Agent 的 aid，必须从允许列表中选择", required = true)
            String aid,
            @P(value = "完整问题及必要上下文", required = true)
            String message) {

        if (!allowedAids.contains(aid)) {
            throw new IllegalArgumentException("关联 Agent 未绑定: " + aid);
        }
        return client.talk(aid, message, context.getUserId());
    }
}
```

装配：

```java
localToolBeans.add(new PlatformKnowledgeTool(
        knowledgeClient, context, binding.getKnowledgeIds()));

localToolBeans.add(new PlatformRelatedAgentTool(
        agentClient, context, binding.getRelAgentAids()));

Map<ToolSpecification, ToolExecutor> tools =
        LocalToolFactory.buildLocalToolsWithThought(localToolBeans, true);
```

不适合注解写法的资源：

- HTTP 插件方法
- MCP Tool

原因：

- 插件方法数量、方法名、参数 Schema 来自平台配置。
- MCP Tool 列表来自 MCP Server 动态发现。
- 注解必须在编译期固定，无法为每个动态方法生成一个注解方法。

这两个资源使用描述驱动：

```java
public final class PlatformPluginMethodTool implements ToolExecutor {

    private final IDesktopPluginClient client;
    private final PlatformToolContext context;
    private final ToolSpecification specification;
    private final Long pluginId;
    private final Long methodId;

    @Override
    public String execute(ToolExecutionRequest request, Object memoryId) {
        Map<String, Object> arguments =
                JsonUtils.readMap(request.arguments());

        return client.invoke(
                pluginId, methodId, arguments, context.getUserId());
    }

    public ToolSpecification specification() {
        return specification;
    }
}
```

```java
public final class PlatformMcpTool implements ToolExecutor {

    private final IDesktopMcpClient client;
    private final PlatformToolContext context;
    private final ToolSpecification specification;
    private final Long pluginId;
    private final Long serverId;
    private final String toolKey;

    @Override
    public String execute(ToolExecutionRequest request, Object memoryId) {
        Map<String, Object> arguments =
                JsonUtils.readMap(request.arguments());

        return client.call(
                pluginId, serverId, toolKey, arguments, context.getUserId());
    }

    public ToolSpecification specification() {
        return specification;
    }
}
```

**推荐原则：**

| 场景 | 写法 |
| --- | --- |
| 工具数量固定、语义稳定 | `@Tool` 注解 + SDK 调用 |
| 工具由平台动态下发 | `ToolSpecification` + 直接调 SDK |
| 是否使用统一网关 | 不使用 |
| 是否使用 AbstractPlatformTool | 可选，仅承载公共异常/超时，不承载资源分发 |

最终实现风格：

```text
知识库 Tool     → @Tool 注解，方法内直接调 IDesktopKnowledgeClient
关联 Agent Tool → @Tool 注解，方法内直接调 IDesktopAgentClient
HTTP 插件 Tool  → 描述驱动，每个方法一个实例，直接调 IDesktopPluginClient
MCP Tool        → 描述驱动，每个 MCP Tool 一个实例，直接调 IDesktopMcpClient
```

这比统一 `AbstractPlatformTool + Gateway + switch` 更直观，也保持了本地 Tool 代码的可读性。

## 4. 桌面端同步与运行时

### 4.1 登录同步与合并规则

**本地 Agent 存储扩展**

本地 Agent 配置增加平台绑定信息：

```java
public static class AgentConfig {
    public String aid;              // 本地 Agent ID，保持不变
    public String name;
    public Integer type;
    public String avatar;
    public String description;
    public AgentSettings agentConfig;
    public PlatformAgentBinding platformAgentBinding; // 新增
    public Map<String, Object> experConfig;
    public String createTime;
    public String modifyTime;
}
```

平台绑定对象：

```java
public static class PlatformAgentBinding {
    public String source = "AGENTHUB";
    public String configAid;              // {userId}-default-desktop
    public Long configVersion;
    public String syncedAt;
    public List<Long> knowledgeIds;
    public List<PlatformPluginBinding> plugins;
    public List<PlatformMcpBinding> mcpPlugins;
    public List<String> relAgentAids;
}
```

`PlatformPluginBinding`：

```text
pluginId
pluginMethodIds
```

`PlatformMcpBinding`：

```text
pluginId
serverIds
```

**本地 aid 与平台 aid 的关系**

本地 Agent 的 `aid` 不修改，避免破坏：

- 已存在会话的 Agent 归属
- 工作空间分组
- 历史消息索引
- 会话标题和看板数据

平台配置 aid 单独保存在：

```text
platformAgentBinding.configAid
```

这样平台默认配置可以稳定使用 `{userId}-default-desktop`，而本地历史数据不受影响。

**同步触发时机**

触发时机：

1. 完成平台登录后。
2. 工作台启动且已登录时。
3. 用户手动点击「同步平台资源」。
4. 后续打开资源面板时按 `configVersion` 按需检查。

不触发：

- 账号状态 60 秒轮询
- 模型列表刷新
- 每次消息发送
- 每次会话切换

资源同步与模型刷新解耦，避免无意义的平台请求。

**默认本地 Agent 绑定**

登录后首次同步：

```text
1. 查询本地是否存在 platformAgentBinding.configAid = {userId}-default-desktop 的 Agent
2. 存在：直接更新资源绑定
3. 不存在：
   a. 优先选择当前内置 Agent（如 AgentHub袋宝工作台）
   b. 写入 platformAgentBinding.configAid
   c. 若没有本地 Agent，则在本地模型可用时创建默认 Agent
4. 平台配置不存在时，由平台侧自动创建空配置
```

**合并规则**

| 配置项 | 合并策略 |
| --- | --- |
| knowledgeIds | 平台覆盖 |
| skillConfig.plugins | 平台覆盖 |
| skillConfig.mcpPlugins | 平台覆盖 |
| relAgentConfig.relAgentAids | 平台覆盖 |
| chatModel / modelIds / defaultModelId | 本地保留，不读取平台值 |
| systemPrompt | 本地保留 |
| chatMemoryConfig | 本地保留 |
| 本地 Skill | 本地保留 |
| workspace / 会话 | 本地保留 |
| name / description / avatar | 本地保留；新建 Agent 时可作为初始值 |

**版本与幂等**

- 本地保存最近一次 `configVersion`。
- 若平台版本未变化，跳过写配置。
- 平台侧每次资源变更递增 `config_version`。
- 更新接口可携带 `expectedVersion` 做乐观锁，版本冲突返回 409。

**停用与删除**

平台配置 `status = DISABLED`：

- 清空本地 `platformAgentBinding` 中的资源列表。
- 保留本地 Agent 本身。
- 保留本地模型、提示词、记忆、会话。

平台配置逻辑删除：

- 同步时按 DISABLED 处理。
- 本地不删除 Agent，避免用户会话丢失。

---

**登录后同步**

```text
用户登录
  └─ AccountPanel 保存平台 JWT
       └─ ChatWorkbench 触发 POST /api/desktop-agent/sync
            └─ 本地 Desktop Server 使用 JWT 调用平台
                 └─ GET /open/v1/desktop/agent-config
                      └─ 平台按 {userId}-default-desktop 查询/创建
                           └─ 返回资源绑定 JSON
                                └─ 本地合并 platformAgentBinding
                                     └─ 新会话启动时加载绑定资源
```

**打开新会话**

```text
创建运行时 Agent
  └─ 读取本地 Agent.platformAgentBinding
       ├─ 知识库绑定 → 注册知识检索工具
       ├─ HTTP 插件绑定 → 注册插件工具
       ├─ MCP 绑定 → 注册 MCP 工具
       └─ 关联 Agent 绑定 → 注册远程 Agent 调用工具
```

---

### 4.2 运行时加载与资源面板

本地工作台运行时增加统一资源解析层：

```text
PlatformResourceResolver
  ├─ resolveKnowledge(binding)
  ├─ resolvePlugins(binding)
  ├─ resolveMcp(binding)
  └─ resolveRelatedAgents(binding)
```

**知识库**

- 只保存知识库 ID。
- 运行时通过平台资源网关或平台开放 API 检索，不把知识库内容复制到本地。
- 需要时在会话上下文注入检索结果。

**HTTP 插件**

- 只保存 `pluginId` 与 `pluginMethodIds`。
- 工具元数据、方法参数、调用凭证由平台提供。
- 本地不保存插件密钥。

**MCP**

- 只保存 `pluginId` 与 `serverIds`。
- 优先通过平台 MCP 代理调用，避免把 MCP Server 凭证下发本地。
- 如果后续支持本地直连，需要单独设计凭证下发与权限模型。

**关联 Agent**

- 只保存 `relAgentAids`。
- 运行时注册类似 `call_related_agent(aid, question)` 的工具。
- 平台侧校验当前用户是否有权访问目标 Agent。

**凭证策略**

平台 JWT 当前只由渲染进程保存并通过请求头透传，不写入本地账号文件。

运行时资源调用建议：

1. 同步配置时使用当前请求的 JWT。
2. 聊天任务启动时捕获任务级账号上下文，仅供该任务内资源工具使用。
3. 不将 JWT 写入 SQLite、config.json 或日志。
4. 定时任务等无交互场景使用专用服务凭证或用户 API Key，后续单独设计。

---

参考 `dt-ai-chat-ui` 沙箱工作台的快捷资源模式：

```text
沙箱工作台
  ├─ 知识库
  ├─ 插件工具
  ├─ MCP
  └─ 关联 Agent
```

后续平台可增加「本地工作台 Agent」资源面板：

```text
本地工作台 Agent
  ├─ 知识库选择
  ├─ HTTP 插件与工具选择
  ├─ MCP 插件与 Server 选择
  └─ 关联 Agent 选择
```

由于 `ai_desktop_agent_config.agent_config` 的结构与沙箱资源结构一致，可复用现有：

- 知识库分页选择
- 插件配置
- MCP 配置
- 关联 Agent 选择

差异仅在于保存目标从沙箱实例配置切换为 `ai_desktop_agent_config`。

本地桌面端 P0 阶段只展示已绑定资源和同步状态，资源编辑优先放在平台侧，避免本地重复实现资源选择器。

---

## 5. 资源能力接入

### 5.1 知识库资源关联

**配置来源**

`agent_config.knowledgeIds`：

```json
{
  "knowledgeIds": [1001, 1002]
}
```

本地只保存知识库 ID，不保存知识库内容和向量配置。

**平台能力**

平台侧可复用：

- 知识库基础服务：查询知识库名称、状态、可见性
- `KnowledgesTool` / `KnowledgeTool`：文档搜索、文档详情、目录浏览
- `OpenPluginKnowledgeController`：现有知识库开放接口

桌面专用接口建议：

```text
GET  /open/v1/desktop/resources/knowledge/search
GET  /open/v1/desktop/resources/knowledge/document
```

**SDK**

```java
public interface IDesktopKnowledgeClient {

    List<DesktopKnowledgeVo> listAvailable(Long userId);

    DesktopKnowledgeSearchResultVo search(
            Long knowledgeId, String question, Long userId);

    DesktopKnowledgeDocumentVo documentDetail(
            Long knowledgeId, String documentId, Long userId);
}
```

**本地 Tool**

```text
platform_knowledge_search
  ├─ knowledgeId
  └─ question
```

可选：

```text
platform_knowledge_document_detail
  ├─ knowledgeId
  └─ documentId
```

会话初始化时：

1. 校验 `knowledgeIds` 是否仍存在且当前用户可见。
2. 拉取知识库名称，写入 Tool 描述和系统提示。
3. 无效知识库跳过，并在资源状态中标记失效。
4. 注册 `platform_knowledge_search`。

**调用流程**

```text
Agent 调用 platform_knowledge_search
  └─ PlatformResourceToolProvider
       └─ IDesktopKnowledgeClient.search
            └─ 平台接口校验用户与知识库权限
                 └─ 平台执行检索
                      └─ 返回文档片段与引用信息
                           └─ 本地 Tool 返回给模型
```

**边界**

- 不把知识库文档全量同步到本地。
- 不缓存敏感文档正文到本地数据库。
- 检索结果做条数和字符数限制。
- 知识库无权限时 Tool 调用返回明确错误，不泄露资源是否存在。
- 单次会话中知识库失效时只降级该工具。

**测试点**

1. 空知识库不注册 Tool。
2. 多知识库选择正确。
3. 无权限知识库被过滤。
4. 检索结果引用知识库名称正确。
5. 知识库删除后 Tool 降级并提示。

### 5.2 HTTP 插件工具资源关联

**配置来源**

`agent_config.skillConfig.plugins`：

```json
{
  "skillConfig": {
    "plugins": [
      {
        "pluginId": 2001,
        "pluginMethodIds": [11, 12]
      }
    ]
  }
}
```

保存的是插件 ID 和插件方法 ID，不保存插件密钥和上游地址。

**平台能力**

平台侧可复用：

- `AiHttpPluginService`
- `AiHttpPluginMethodService`
- HTTP 插件工具执行器
- `OpenResourceController` 插件分页接口，用于资源选择 UI

桌面专用接口建议：

```text
GET  /open/v1/desktop/resources/plugin/tools
POST /open/v1/desktop/resources/plugin/invoke
```

**SDK**

```java
public interface IDesktopPluginClient {

    List<DesktopPluginToolVo> listTools(
            Long pluginId, List<Long> pluginMethodIds, Long userId);

    DesktopPluginInvokeResultVo invoke(
            Long pluginId, Long methodId, Map<String, Object> arguments, Long userId);
}
```

**本地 Tool**

每个插件方法注册一个 Tool：

```text
platform_plugin_{pluginId}_{methodId}
```

Tool 元数据来自平台：

- 名称
- 描述
- 参数 Schema
- 返回类型说明
- 超时时间

本地只做 Tool 包装，不解析插件真实上游地址。

**调用流程**

```text
Agent 调用插件 Tool
  └─ PlatformResourceToolProvider
       └─ IDesktopPluginClient.invoke
            └─ 平台校验插件、方法、用户权限
                 └─ 平台执行 HTTP 插件调用
                      └─ 返回结构化结果或错误
```

**边界**

- 插件密钥只存在平台侧。
- 插件方法必须属于所选插件。
- 插件被停用后，本地 Tool 调用返回资源不可用。
- 单个方法失效时只移除对应 Tool。
- 对参数大小、响应大小、超时做限制。
- 工具名必须带 `platform_plugin_` 前缀，避免和本地 Tool 冲突。

**测试点**

1. 按 `pluginMethodIds` 精确注册 Tool。
2. 方法不属于插件时校验失败。
3. 无权限插件被过滤。
4. 插件停用后 Tool 降级。
5. 调用参数 Schema 与平台一致。
6. 超时和失败信息可读。

### 5.3 MCP 资源关联

**配置来源**

`agent_config.skillConfig.mcpPlugins`：

```json
{
  "skillConfig": {
    "mcpPlugins": [
      {
        "pluginId": 3001,
        "serverIds": [21, 22]
      }
    ]
  }
}
```

**平台能力**

平台侧可复用：

- `McpPluginService`
- `McpServerService`
- `McpAgentToolLoader`
- `OpenResourceController` MCP 插件分页接口

桌面专用接口建议：

```text
GET  /open/v1/desktop/resources/mcp/tools
POST /open/v1/desktop/resources/mcp/call
```

**SDK**

```java
public interface IDesktopMcpClient {

    List<DesktopMcpToolVo> listTools(
            Long pluginId, List<Long> serverIds, Long userId);

    DesktopMcpCallResultVo call(
            Long pluginId, Long serverId, String toolName,
            Map<String, Object> arguments, Long userId);
}
```

**本地 Tool**

每个 MCP 工具注册一个 Tool：

```text
platform_mcp_{pluginId}_{serverId}_{toolName}
```

Tool Schema 由平台返回，不在本地硬编码。

**调用流程**

```text
Agent 调用 MCP Tool
  └─ PlatformResourceToolProvider
       └─ IDesktopMcpClient.call
            └─ 平台校验 MCP Server 与用户权限
                 └─ 平台代理 MCP 调用
                      └─ 返回工具结果
```

**边界**

- 默认由平台代理 MCP 调用，本地不持有 MCP Server 凭证。
- MCP Server 必须属于所选 `pluginId`。
- 只允许平台返回的工具名，不接受模型随意构造。
- 对连接超时、调用超时、响应大小做限制。
- MCP 工具列表按会话缓存，配置版本变化后刷新。
- 单个 Server 不可用时只影响对应 Tool。

**测试点**

1. 只加载配置中的 `serverIds`。
2. MCP 工具 Schema 正确注册。
3. 非白名单工具名调用被拒绝。
4. Server 停用后 Tool 降级。
5. 调用超时不会阻塞其他 Tool。
6. MCP 配置更新后本地重新加载。

### 5.4 关联 Agent 资源关联

**配置来源**

`agent_config.relAgentConfig.relAgentAids`：

```json
{
  "relAgentConfig": {
    "relAgentAids": ["agent-aid-1", "agent-aid-2"]
  }
}
```

**平台能力**

平台侧可复用：

- `AgentConfigService.getAgentReadableDetailByAid`
- `OpenAgentApiService.chatFromInnerAgent`
- `OpenAgentApiController.talkWithAgent`
- `RelAgentsTool`

桌面专用接口建议：

```text
GET  /open/v1/desktop/resources/agent/detail
POST /open/v1/desktop/resources/agent/talk
```

**SDK**

```java
public interface IDesktopAgentClient {

    DesktopRelatedAgentVo detail(String aid, Long userId);

    DesktopRelatedAgentReplyVo talk(
            String aid, String message, Long userId);
}
```

**本地 Tool**

```text
platform_agent_detail
  └─ aid
```

```text
platform_agent_talk
  ├─ aid
  └─ message
```

会话初始化时：

1. 拉取每个关联 Agent 的详情。
2. 将 Agent 名称和描述拼入系统提示，说明可用关联 Agent。
3. 注册 `platform_agent_detail` 与 `platform_agent_talk`。
4. 不把完整 Agent 配置下发本地。

**调用流程**

```text
Agent 调用 platform_agent_talk
  └─ PlatformResourceToolProvider
       └─ IDesktopAgentClient.talk
            └─ 平台校验目标 Agent 发布状态与访问权限
                 └─ 平台内部调用目标 Agent
                      └─ 返回最终回答
```

**边界**

- 只允许调用 `relAgentAids` 中的 Agent。
- 每次调用重新校验权限，不能只依赖同步时快照。
- 目标 Agent 必须已发布且当前用户可见。
- 增加调用深度限制，避免 Agent 相互调用形成环。
- 单轮对话限制关联 Agent 调用次数。
- 不向本地暴露目标 Agent 的模型、插件、MCP 等内部配置。

**测试点**

1. 只注册配置中的关联 Agent。
2. 详情获取失败时跳过对应 Agent。
3. 未授权 Agent 调用被拒绝。
4. 关联 Agent 返回最终回答。
5. 循环调用被深度限制拦截。
6. 单轮调用次数超限被拦截。

## 6. 安全、兼容与实施

### 6.1 安全与兼容

**资源权限**

更新配置时校验：

- 知识库属于当前用户或已授权。
- 插件和插件方法可见且启用。
- MCP Server 可见且启用。
- 关联 Agent 已发布且当前用户有访问权限。
- 资源未删除、未停用。

**JSON 限制**

- `agent_config` 最大 64 KB。
- `knowledgeIds`、`pluginMethodIds`、`serverIds`、`relAgentAids` 去重。
- 单类资源数量建议上限：
  - 知识库 20
  - 插件 20
  - MCP 插件 20
  - 关联 Agent 20
- 禁止写入本地运行时字段。

**防越权**

- `user_id` 只从登录态获取，不接受前端传入。
- aid 只能由当前用户规则生成，不接受任意跨用户 aid 查询。
- 关联 Agent 调用时再次校验权限，不能只依赖配置写入时的快照。

---

**平台侧**

新增表，不修改 `agent_config` 现有结构。

首次查询默认配置时自动创建：

```text
{userId}-default-desktop
```

不需要批量初始化历史用户。

**桌面侧**

旧版本本地 Agent 没有 `platformAgentBinding`：

- 读取时视为未绑定。
- 登录同步时自动绑定当前内置 Agent。
- 不修改本地 Agent aid。
- 不修改已有会话和模型配置。

**后续多配置**

如果后续支持多个本地工作台 Agent：

```text
{userId}-default-desktop
{userId}-coding-desktop
{userId}-research-desktop
```

本地 Agent 通过 `platformAgentBinding.configAid` 与平台配置一一对应。

---

### 6.2 实现落地与模块规划

**仓库与模块拆分**

```text
ai-chat
├─ sql/increment/1.3/
│    └─ 20261218000000_v1.3.x.sql          # ai_desktop_agent_config 增量 SQL
└─ dt-ai-chat-sdk
     └─ src/main/java/com/dtstack/ai/chat/sdk/
          ├─ domain/vo/DesktopAgent*.java
          ├─ domain/req/DesktopAgent*.java
          └─ feign/gateway/
               ├─ IGatewayDesktopAgentClient.java
               ├─ IDesktopResourceToolClient.java
               ├─ IDesktopKnowledgeClient.java
               ├─ IDesktopPluginClient.java
               ├─ IDesktopMcpClient.java
               └─ IDesktopAgentClient.java

AgentForge-Desktop
├─ agentforge-desktop-server
│    └─ modules/account
│         ├─ agent/
│         │    ├─ DesktopAgentConfigSyncService.java
│         │    ├─ PlatformAgentBinding.java
│         │    └─ tools/
│         │         ├─ PlatformResourceToolAssembler.java
│         │         ├─ common/PlatformToolContext.java
│         │         ├─ common/PlatformResourceKind.java
│         │         ├─ knowledge/PlatformKnowledgeTool.java
│         │         ├─ plugin/PlatformPluginMethodTool.java
│         │         ├─ mcp/PlatformMcpTool.java
│         │         └─ agent/PlatformRelatedAgentTool.java
│         ├─ controller/DesktopAgentController.java
│         └─ factory/AccountSdkClients.java
│    └─ store/DesktopConfigStore.java
│         ├─ AgentConfig.platformAgentBinding
│         └─ PlatformAgentBinding
│
└─ agentforge-desktop-ui
     └─ src
          ├─ api/desktopAgent.js
          ├─ components/platform/
          │    ├─ PlatformResourceQuickPanel.vue
          │    └─ PlatformResourceBindingDrawer.vue
          └─ pages/platform/PlatformResourcePage.vue
```

**平台侧落地内容**

1. 增量 SQL：新增 `ai_desktop_agent_config`。
2. SDK 契约：
   - 配置同步：`IGatewayDesktopAgentClient`
   - Tool 描述：`IDesktopResourceToolClient`
   - 能力调用：知识库、插件、MCP、关联 Agent 四个客户端
3. 平台接口实现：
   - `/open/v1/desktop/agent-config`
   - `/open/v1/desktop/resources/tools/describe`
   - `/open/v1/desktop/resources/knowledge/*`
   - `/open/v1/desktop/resources/plugin/*`
   - `/open/v1/desktop/resources/mcp/*`
   - `/open/v1/desktop/resources/agent/*`
4. 平台 Tool 描述生成：
   - `DesktopResourceToolDescriptorService`
   - 知识库、插件、MCP、关联 Agent 各一个 Describer
   - Tool 名称、描述、参数 Schema 由平台统一产出

**桌面工具模块**

按资源拆分目录：

```text
modules/account/agent/tools/
├─ PlatformResourceToolAssembler.java
├─ common/
│    ├─ PlatformToolContext.java
│    └─ PlatformResourceKind.java
├─ knowledge/
│    └─ PlatformKnowledgeTool.java
├─ plugin/
│    └─ PlatformPluginMethodTool.java
├─ mcp/
│    └─ PlatformMcpTool.java
└─ agent/
     └─ PlatformRelatedAgentTool.java
```

实现约定：

- 知识库、关联 Agent：`@Tool` 注解方法，方法内直接调 SDK。
- HTTP 插件、MCP：描述驱动，每个方法/工具一个实例，实例内直接调 SDK。
- 不实现统一资源分发器和万能 `platform_resource_call`。
- 公共 Token、超时、错误转换放在工具上下文或轻量基类中。

**桌面工作台挂载**

1. 登录后同步：

```text
DesktopAgentController
  ├─ POST /api/desktop-agent/sync
  └─ GET  /api/desktop-agent/status
```

2. 本地 Agent 扩展：

```text
AgentConfig.platformAgentBinding
  ├─ configAid
  ├─ configVersion
  ├─ knowledgeIds
  ├─ plugins
  ├─ mcpPlugins
  ├─ relAgentAids
  └─ syncedAt
```

3. Agent 运行时装配：

```text
AgentRuntimeService.buildAgent()
  ├─ 本地 Tool
  ├─ PlatformResourceToolAssembler
  │    ├─ 获取 Tool 描述
  │    ├─ 按资源类型创建 Tool
  │    └─ 转为 Map<ToolSpecification, ToolExecutor>
  └─ HarnessAgent.additionalTools(合并结果)
```

4. 同步原则：

- 登录后同步一次
- 手动刷新可再次同步
- 资源版本变化后新会话生效
- 不覆盖本地模型、系统提示词、记忆、本地 Skill、工作区

**本地主页左侧资源快速配置**

左侧栏增加平台资源快捷区：

```text
PlatformResourceQuickPanel
  ├─ 知识库   已绑定 N 个
  ├─ 插件工具 已绑定 N 个
  ├─ MCP      已绑定 N 个
  └─ 关联Agent 已绑定 N 个
  ├─ 同步状态 / 更新时间
  └─ 操作：刷新同步、管理资源
```

交互：

- 点击某一资源类型打开 `PlatformResourceBindingDrawer`。
- 抽屉中展示平台可绑定资源、当前已选状态、失效状态。
- 保存后调用本地接口更新平台配置，再同步回本地 Agent。
- 本地只做展示和选择，资源元数据来自平台接口。

**本地资源绑定页面渲染**

新增页面：

```text
/platform-resources
```

组件：

```text
PlatformResourcePage
  ├─ 知识库列表
  ├─ HTTP 插件与工具列表
  ├─ MCP 插件与 Server 列表
  └─ 关联 Agent 列表
```

渲染要求：

- 显示资源名称、类型、状态、是否已绑定。
- 显示失效资源和失效原因。
- 支持搜索、分页、刷新。
- 保存后显示同步结果和配置版本。
- 平台资源列表通过本地接口代理平台开放接口，前端不直接访问平台内部 API。

**本地接口规划**

```text
GET  /api/desktop-agent/status
POST /api/desktop-agent/sync
GET  /api/desktop-agent/resources/knowledge
GET  /api/desktop-agent/resources/plugins
GET  /api/desktop-agent/resources/mcp
GET  /api/desktop-agent/resources/agents
POST /api/desktop-agent/resources/bind
```

这些接口由本地 Desktop Server 使用 SDK 调平台接口，统一处理平台 JWT 和错误。

**实施顺序**

1. 平台增量 SQL 与 SDK 契约。
2. 平台配置接口与 Tool 描述接口。
3. 桌面同步服务与本地 `platformAgentBinding`。
4. 四个资源 Tool 模块。
5. Agent 运行时装配。
6. 左侧资源快捷区与资源绑定页面。
7. 资源失效、版本冲突、权限错误处理。
8. 单测、联调、UI 构建和桌面打包验证。

**验收标准**

- 登录后自动拉取默认配置。
- 左侧栏可看到四类资源绑定数量和同步状态。
- 修改配置后新会话的 Tool 列表更新。
- 知识库、插件、MCP、关联 Agent 都能被模型正确调用。
- 本地模型、提示词、记忆和本地 Skill 不被覆盖。
- 平台资源失效时只降级对应 Tool。
- 不暴露平台密钥、MCP 凭证或内部 Service。

### 6.3 实施阶段与结论

**P0：配置同步**

- 新增 `ai_desktop_agent_config` 表。
- 平台 GET/PUT 接口。
- SDK 客户端。
- 登录后同步到本地 `platformAgentBinding`。
- 桌面端只读展示绑定状态。

**P1：资源可用**

- 知识库检索工具。
- HTTP 插件工具。
- MCP 工具。
- 关联 Agent 调用工具。
- 资源不可用时的降级与提示。

**P2：平台资源编辑 UI**

- 新增本地工作台 Agent 资源面板。
- 复用沙箱工作台的知识库、插件、MCP、关联 Agent 选择能力。
- 增加同步状态、资源版本、失效资源提示。

---

1. 关联 Agent 的调用权限是否与 Agent 广场公开权限一致，还是单独授权。
2. MCP 是否统一走平台代理，还是允许本地直连。
3. 知识库检索是走平台 API，还是允许本地缓存索引。
4. 定时任务场景使用何种长期凭证。
5. 是否需要支持同一用户多个桌面 Agent 配置。
6. `name/description/avatar` 是否允许平台配置覆盖本地默认 Agent 展示信息。

---

本方案将「本地工作台 Agent」拆成两类配置：

- 本地运行时配置：模型、提示词、记忆、Skill、工作区、会话。
- 平台资源绑定：知识库、HTTP 插件、MCP、关联 Agent。

平台通过 `ai_desktop_agent_config` 按 `{userId}-default-desktop` 保存资源绑定；桌面登录后拉取并写入本地 Agent 的 `platformAgentBinding`，不覆盖本地模型与提示词。后续资源执行和沙箱式资源选择 UI 均基于这一份绑定配置演进。
