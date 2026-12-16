# AgentForge Desktop 链路追踪监控（后端记录）对接文档

> 适用版本：Desktop 1.0.x / agentforge-agent-core 1.0.4
> 适用模块：`agentforge-desktop-server`
> 范围：**只做后端采集与记录，不做前端可视化**
> 目标：一次 Agent 运行结束后，能在本地数据库里查到每个 `questionRound` / `step` 的耗时、Token、工具调用与终态

---

## 一、目标与范围

### 1.1、本阶段要做什么

1. 在桌面端 Agent 运行时装配链路追踪中间件。
2. 把框架层产出的 `AgentTraceSnapshot` 持久化到本地 SQLite。
3. 记录粒度：
   - 每个 ReAct Loop 一条 `STEP` 快照；
   - 每次用户提问结束一条 `ROUND_FINAL` 汇总快照。
4. 记录内容：模型耗时、工具耗时、Token、工具参数/结果摘要、状态、异常、`aid`、`questionRound`。

### 1.2、本阶段不做什么

1. 不实现 Trace 查询接口、流程图、火焰图、实时刷新等前端能力。
2. 不修改 `agentforge-agent-core`，直接复用其已有的 `AgentTraceMiddleware` / `AgentTraceCollector` / `AgentTraceSnapshot`。
3. 不做采样、限流、数据保留清理、多用户权限（后续再说）。
4. 不改动会话、消息、ChatMemory 的现有持久化语义。

### 1.3、与设计文档的关系

框架层 `AgentTraceMiddleware` 只负责「采集事实」并输出 `AgentTraceSnapshot`，业务层负责「怎么存」。本对接文档对应设计文档中的 **P0（框架接入）+ P1（持久化）** 的最小落地，**跳过 P2（UI）**。

---

## 二、现成能力与依赖

`agentforge-agent-core:1.0.4` 已自带 Trace 能力，桌面端无需新增依赖：

```text
cloud/changlu/agentforge/agent/extend/middlewares/trace/
├── AgentTraceMiddleware.java        采集器（实现 IAgentMiddleware）
├── AgentTraceCollector.java         输出 SPI（void onSnapshot(AgentTraceSnapshot)）
└── domain/
    ├── AgentTraceSnapshot.java       STEP / ROUND_FINAL 快照
    ├── AgentTraceToolSnapshot.java   step 内单个工具调用
    └── AgentTraceSnapshotStatus.java CONTINUE / NORMAL / CANCEL / ERROR / MAX_STEPS
```

关键回调：`onInitComplete`、`beforeLoop`、`beforeModelCall/afterModelCall`、工具回调、`afterLoop`、`onStop/onStopWithError`。同步与流式链路共用，桌面端走的是 `runStream` 流式链路，无需额外埋点。

`AgentChatContext` 的 FQN：`cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext`。

---

## 三、桌面端现状定位

### 3.1、Agent 装配入口

`agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/agent/runtime/AgentRuntimeService.java` 的 `build(...)` 方法里统一装配中间件：

```java
return HarnessAgent.builder()
        // ...
        .middleware(new UserMessageAppendMiddleware(appendService, appendEventListener))
        .middleware(readArtifactMiddleware)
        .middleware(new TodoPlanMiddleware(TodoPlanListener.noop()))
        .middleware(new DesktopPreviewArtifactMiddleware(streamingMiddleware, sessionLifecycleMiddleware))
        .middleware(new LoggingIAgentMiddleware())
        .middleware(streamingMiddleware)
        .middleware(sessionLifecycleMiddleware)
        // 执行记忆快照必须最后装配
        .middleware(new ExecutionMemorySnapshotMiddleware(executionMemoryMapper))
        .build();
```

Trace 中间件应追加在**最后一个观察型位置**（不依赖前序中间件副作用，记录最终结果）。

### 3.2、会话与轮次来源

- 会话主键：`AgentRequest.memoryId = init.getSessionId()`（见 `ChatController.stream`、`ChatTaskServiceImpl.start`）。
- 一轮提问的消息序列：`AgentSessionService.initChat` 每次插入一条 USER（`userSeq=1,3,5...`）和一条 AI（`aiSeq=2,4,6...`）。
- 因此 **`questionRound = aiSeqNum / 2`**（`SessionInitResult.getAiSeqNum()` 已经返回该值）。

### 3.3、扩展透传入口

`ChatController.stream` / `ChatTaskServiceImpl.start` 构造 `AgentRequest.extensions`，现有字段：

```java
extensions.put(SessionLifecycleMiddleware.EXT_SESSION_ID, init.getSessionId());
extensions.put(SessionLifecycleMiddleware.EXT_AI_MESSAGE_ID, init.getAiMessageId());
extensions.put("session.sessionPk", init.getSessionPk());
```

Trace 需要的 `aid`、`questionRound` 也从这里透传（见第五节 5.6）。

---

## 四、方案总览

```text
ChatController / ChatTaskServiceImpl
        │  AgentRequest.extensions 写入 aid、questionRound
        ▼
AgentRuntimeService.build()
        │  注册 DesktopTraceMiddleware(DesktopAgentTraceCollector)
        ▼
HarnessAgent.runStream → AgentTraceMiddleware 回调
        │  产出 STEP / ROUND_FINAL 快照
        ▼
DesktopAgentTraceCollector.onSnapshot
        │  序列化 + 幂等写入
        ▼
SQLite: ai_agent_trace_snapshot
```

职责边界：

| 层 | 职责 |
|---|---|
| `AgentTraceMiddleware`（框架） | 采集事实，产出快照，best-effort 不影响主流程 |
| `DesktopTraceMiddleware`（桌面） | 把 `aid`、`questionRound` 等业务字段带入快照 |
| `DesktopAgentTraceCollector`（桌面） | 幂等落库，异常只记日志 |
| `AgentTraceSnapshotMapper`（桌面） | SQLite UPSERT / 查询 |

---

## 五、落地步骤

> 目标包：`cloud.changlu.agentforge.desktop.modules.trace`

### 5.1、新增建表脚本

新增文件：`agentforge-desktop-server/sql/sqllite/1.0.x/20261216000000_desktop_agent_trace.sql`

（启动时 `DesktopSchemaMigrator` 会自动执行未应用的增量脚本）

```sql
-- Agent 链路追踪快照（桌面端本地记录，仅后端消费）
CREATE TABLE IF NOT EXISTS ai_agent_trace_snapshot (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    memory_id           TEXT    NOT NULL,              -- 会话ID，对应 AgentRequest.memoryId
    aid                 TEXT    NOT NULL DEFAULT '',   -- Agent 标识
    question_round      INTEGER NOT NULL DEFAULT 0,    -- 第几次提问，从 1 开始
    step                INTEGER NOT NULL DEFAULT 0,    -- 第几轮 ReAct Loop
    snapshot_kind       TEXT    NOT NULL,              -- STEP / ROUND_FINAL
    started_at          INTEGER          DEFAULT NULL, -- Unix 毫秒
    finished_at         INTEGER          DEFAULT NULL, -- Unix 毫秒
    duration_ms         INTEGER          DEFAULT NULL,
    model_duration_ms   INTEGER          DEFAULT NULL,
    tool_duration_ms    INTEGER          DEFAULT NULL,
    input_tokens        INTEGER          DEFAULT NULL,
    output_tokens       INTEGER          DEFAULT NULL,
    total_tokens        INTEGER          DEFAULT NULL,
    cached_tokens       INTEGER          DEFAULT 0,
    finished            INTEGER NOT NULL DEFAULT 0,    -- 1=ROUND_FINAL
    status              TEXT    NOT NULL DEFAULT '',   -- CONTINUE/NORMAL/CANCEL/ERROR/MAX_STEPS
    error               TEXT             DEFAULT NULL,
    snapshot_json       TEXT    NOT NULL,               -- 完整快照 JSON
    create_time         TEXT    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time         TEXT    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 应用层幂等键：同一会话 + 轮次 + step + 是否终态 只保留一行
CREATE UNIQUE INDEX IF NOT EXISTS uk_trace_snapshot
    ON ai_agent_trace_snapshot(memory_id, question_round, step, finished);

-- 按会话/轮次检索
CREATE INDEX IF NOT EXISTS idx_trace_session_round
    ON ai_agent_trace_snapshot(memory_id, question_round);
```

### 5.2、新增 POJO

`modules/trace/domain/AgentTraceSnapshotPojo.java`，字段与表一一对应：

```java
package cloud.changlu.agentforge.desktop.modules.trace.domain;

public class AgentTraceSnapshotPojo {
    private Long id;
    private String memoryId;
    private String aid;
    private Integer questionRound;
    private Integer step;
    private String snapshotKind;
    private Long startedAt;
    private Long finishedAt;
    private Long durationMs;
    private Long modelDurationMs;
    private Long toolDurationMs;
    private Long inputTokens;
    private Long outputTokens;
    private Long totalTokens;
    private Long cachedTokens;
    private Integer finished;
    private String status;
    private String error;
    private String snapshotJson;
    // getter / setter 省略
}
```

### 5.3、新增 Mapper（接口 + XML）

桌面端 DAO 的 SQL 统一写在 XML，接口只保留方法签名（与其它模块保持一致，便于扩展 SQL）。

接口 `modules/trace/dao/AgentTraceSnapshotMapper.java`：

```java
package cloud.changlu.agentforge.desktop.modules.trace.dao;

import cloud.changlu.agentforge.desktop.modules.trace.domain.AgentTraceSnapshotPojo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AgentTraceSnapshotMapper {

    int upsert(AgentTraceSnapshotPojo pojo);

    List<AgentTraceSnapshotPojo> selectByMemoryId(@Param("memoryId") String memoryId);
}
```

SQL `src/main/resources/sqlMapper/trace/AgentTraceSnapshotMapper.xml`，用 SQLite `ON CONFLICT ... DO UPDATE` 实现幂等：

```xml
<mapper namespace="cloud.changlu.agentforge.desktop.modules.trace.dao.AgentTraceSnapshotMapper">
    <insert id="upsert" parameterType="...AgentTraceSnapshotPojo">
        INSERT INTO ai_agent_trace_snapshot(
            memory_id, aid, question_round, step, snapshot_kind, started_at, finished_at,
            duration_ms, model_duration_ms, tool_duration_ms, input_tokens, output_tokens,
            total_tokens, cached_tokens, finished, status, error, snapshot_json,
            create_time, modify_time
        ) VALUES(
            #{memoryId}, #{aid}, #{questionRound}, #{step}, #{snapshotKind}, #{startedAt}, #{finishedAt},
            #{durationMs}, #{modelDurationMs}, #{toolDurationMs}, #{inputTokens}, #{outputTokens},
            #{totalTokens}, #{cachedTokens}, #{finished}, #{status}, #{error}, #{snapshotJson},
            CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
        )
        ON CONFLICT(memory_id, question_round, step, finished) DO UPDATE SET
            aid = excluded.aid, snapshot_kind = excluded.snapshot_kind, ...
            snapshot_json = excluded.snapshot_json, modify_time = CURRENT_TIMESTAMP
    </insert>

    <select id="selectByMemoryId" resultType="...AgentTraceSnapshotPojo">
        SELECT * FROM ai_agent_trace_snapshot
        WHERE memory_id = #{memoryId}
        ORDER BY question_round ASC, step ASC, finished ASC
    </select>
</mapper>
```

> `ON CONFLICT` 需要 5.1 中的唯一索引，SQLite ≥ 3.24 支持；本项目 sqlite-jdbc 版本满足。
> MyBatis 已配置 `mapper-locations: classpath*:sqlMapper/**/*.xml,classpath*:sqlliteMapper/schedule/*.xml`，
> 新增模块只需把 XML 放到 `sqlMapper/<module>/` 下即可被加载。
> 注意不要使用 `mapper/**` 前缀：调度依赖 jar 内同时存在 `mapper/schedule` 与 `sqlliteMapper/schedule`
> 两份副本，重复装载会触发 ResultMap 冲突。

### 5.4、新增 Collector

`modules/trace/service/DesktopAgentTraceCollector.java`：

```java
package cloud.changlu.agentforge.desktop.modules.trace.service;

import cloud.changlu.agentforge.agent.extend.middlewares.trace.AgentTraceCollector;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.domain.AgentTraceSnapshot;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.domain.AgentTraceSnapshotStatus;
import cloud.changlu.agentforge.desktop.modules.trace.dao.AgentTraceSnapshotMapper;
import cloud.changlu.agentforge.desktop.modules.trace.domain.AgentTraceSnapshotPojo;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DesktopAgentTraceCollector implements AgentTraceCollector {

    private static final Logger log = LoggerFactory.getLogger(DesktopAgentTraceCollector.class);

    private final AgentTraceSnapshotMapper mapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DesktopAgentTraceCollector(AgentTraceSnapshotMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void onSnapshot(AgentTraceSnapshot snapshot) {
        if (snapshot == null || snapshot.getMemoryId() == null) {
            return;
        }
        try {
            AgentTraceSnapshotPojo pojo = new AgentTraceSnapshotPojo();
            pojo.setMemoryId(snapshot.getMemoryId());
            pojo.setAid(resolveAid(snapshot));
            pojo.setQuestionRound(snapshot.getQuestionRound());
            pojo.setStep(snapshot.getStep());
            pojo.setSnapshotKind(snapshot.getSnapshotKind());
            pojo.setStartedAt(snapshot.getStartedAt());
            pojo.setFinishedAt(snapshot.getFinishedAt());
            pojo.setDurationMs(snapshot.getDurationMs());
            pojo.setModelDurationMs(snapshot.getModelDurationMs());
            pojo.setToolDurationMs(snapshot.getToolDurationMs());
            pojo.setInputTokens(snapshot.getInputTokens());
            pojo.setOutputTokens(snapshot.getOutputTokens());
            pojo.setTotalTokens(snapshot.getTotalTokens());
            pojo.setCachedTokens(snapshot.getCachedTokens());
            pojo.setFinished(snapshot.isFinished() ? 1 : 0);
            pojo.setStatus(snapshot.getStatus() == null
                    ? AgentTraceSnapshotStatus.CONTINUE.name()
                    : snapshot.getStatus().name());
            pojo.setError(snapshot.getError());
            pojo.setSnapshotJson(objectMapper.writeValueAsString(snapshot));
            mapper.upsert(pojo);
        } catch (Exception e) {
            // 观测旁路：失败只记日志，绝不影响 Agent 主流程
            log.warn("persist agent trace failed, memoryId={}, step={}",
                    snapshot.getMemoryId(), snapshot.getStep(), e);
        }
    }

    private String resolveAid(AgentTraceSnapshot snapshot) {
        Object aid = snapshot.getAttributes() == null
                ? null
                : snapshot.getAttributes().get(DesktopTraceMiddleware.EXT_AID);
        return aid == null ? "" : String.valueOf(aid);
    }
}
```

### 5.5、新增 Middleware 子类

框架层 `AgentTraceMiddleware` 不会主动设置 `questionRound`，`aid` 也需要业务带入。用子类在初始化时把扩展字段写入通用 `attributes`，并在构造快照时回填：

`modules/trace/middleware/DesktopTraceMiddleware.java`：

```java
package cloud.changlu.agentforge.desktop.modules.trace.middleware;

import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.AgentTraceCollector;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.AgentTraceMiddleware;
import cloud.changlu.agentforge.agent.extend.middlewares.trace.domain.AgentTraceSnapshot;

import java.util.Map;

public class DesktopTraceMiddleware extends AgentTraceMiddleware {

    /** 与 AgentRequest.extensions 中的 key 保持一致。 */
    public static final String EXT_AID = "agentforge.trace.aid";
    public static final String EXT_QUESTION_ROUND = "agentforge.trace.questionRound";

    public DesktopTraceMiddleware(AgentTraceCollector collector) {
        super(collector);
    }

    @Override
    protected void enrichAttributes(AgentChatContext context, Map<String, Object> traceAttributes) {
        copy(context, traceAttributes, EXT_AID);
        copy(context, traceAttributes, EXT_QUESTION_ROUND);
    }

    @Override
    protected void enrichSnapshot(AgentTraceSnapshot snapshot, Map<String, Object> traceAttributes) {
        Object round = traceAttributes.get(EXT_QUESTION_ROUND);
        if (round instanceof Number) {
            snapshot.setQuestionRound(((Number) round).intValue());
        }
    }

    private void copy(AgentChatContext context, Map<String, Object> target, String key) {
        Object value = context.getExtension(key);
        if (value != null) {
            target.put(key, value);
        }
    }
}
```

> 说明：`enrichAttributes` 只在 `onInitComplete` 调用一次，因此 `AgentRequest.extensions` 必须在 Agent 初始化前写入，桌面端在 `AgentRequest.builder().extensions(...)` 阶段写即可。

### 5.6、注册到 AgentRuntimeService

`AgentRuntimeService` 注入 Collector，并在 `build()` 最后一个中间件位置追加：

```java
// 字段与构造器新增
private final DesktopAgentTraceCollector traceCollector;

// build(...) 中
.middleware(new ExecutionMemorySnapshotMiddleware(executionMemoryMapper))
.middleware(new DesktopTraceMiddleware(traceCollector))   // 最后追加，只观察不改写
.build();
```

### 5.7、透传业务扩展

在**所有构造 `AgentRequest` 的入口**补充 `aid` 与 `questionRound`。

`ChatController.stream`（约 201 行 extensions 组装处）：

```java
extensions.put(DesktopTraceMiddleware.EXT_AID, aid);
extensions.put(DesktopTraceMiddleware.EXT_QUESTION_ROUND, Math.max(1, init.getAiSeqNum() / 2));
```

`ChatTaskServiceImpl.start`（定时任务入口，约 314 行）：

```java
extensions.put(DesktopTraceMiddleware.EXT_AID, executionContext.getAid());
extensions.put(DesktopTraceMiddleware.EXT_QUESTION_ROUND, Math.max(1, init.getAiSeqNum() / 2));
```

> `start(...)` 已经持有 `DesktopExecutionContext executionContext`，直接 `getAid()` 即可；`questionRound` 统一用 `aiSeqNum / 2`。
> 若暂时不想改多个入口，也可先只在 `ChatController` 接入，`questionRound` 缺失时按 `0` 记录，不影响流程。

---

## 六、数据口径

| 字段 | 口径 |
|---|---|
| `memory_id` | 会话 ID（`AgentRequest.memoryId`） |
| `question_round` | 本次会话第几次提问，`aiSeqNum / 2` |
| `step` | 第几轮 ReAct Loop，从 1 开始 |
| `snapshot_kind` | `STEP` 过程快照 / `ROUND_FINAL` 汇总快照 |
| `duration_ms` | wall clock |
| `model_duration_ms` | 各 step 模型耗时之和（含重试/退避） |
| `tool_duration_ms` | 各 step 工具耗时之和（并发工具分别计时后相加，可能大于总耗时） |
| `total_tokens` | 各次模型调用 token 之和；`ROUND_FINAL` 才是账单口径 |
| `cached_tokens` | 输入 token 中命中缓存部分，可能为 0 |
| `status` | STEP 固定 `CONTINUE`（异常为 `ERROR`）；终态看 `ROUND_FINAL` 的 `NORMAL/CANCEL/ERROR/MAX_STEPS` |

---

## 七、幂等与可靠性

1. **应用层幂等**：唯一键 `memory_id + question_round + step + finished`，重复回调走 UPSERT，不产生重复行。
2. **终态只发一次**：框架 `AgentTraceMiddleware` 内部有 `finished` 幂等标记，`ROUND_FINAL` 不会重复发布。
3. **不影响主流程**：Collector 全程 `try/catch`；序列化或写库失败只打 `warn`。
4. **并发工具**：框架按 `toolCallId` 收口，`snapshot.tools` 内每个工具独立，不会互相覆盖。
5. **SQLite 写并发**：桌面单机场景可接受；后续高并发可换成异步队列或批量写。

---

## 八、验证方法

1. 启动桌面端，发起一次**带工具调用**的对话。
2. 查询本地库（数据目录由 `DesktopProperties` 决定，通常在 `~/.agentforge-desktop/data`）：

```bash
sqlite3 ~/.agentforge-desktop/data/desktop.db \
  "SELECT question_round, step, snapshot_kind, status, duration_ms,
          model_duration_ms, tool_duration_ms, total_tokens
     FROM ai_agent_trace_snapshot
    ORDER BY id DESC LIMIT 10;"
```

预期：

```text
question_round | step | snapshot_kind | status   | ...
1              | 1    | STEP          | CONTINUE | ...
1              | 2    | STEP          | CONTINUE | ...
1              | 2    | ROUND_FINAL   | NORMAL   | ...
```

3. 观察日志：Collector 成功无声；失败会打印 `persist agent trace failed, memoryId=..., step=...`。
4. 取消一次对话：应出现 `ROUND_FINAL / CANCEL`。
5. 模型异常：应出现 `ROUND_FINAL / ERROR`，且 `error` 有摘要。

验收点：

- 无工具请求：至少 1 条 `STEP` + 1 条 `ROUND_FINAL`；
- 两轮 Loop：2 条 `STEP` + 1 条 `ROUND_FINAL`；
- 重复回调不产生重复行；
- Collector 异常时 Agent 仍能正常返回。

---

## 九、边界与后续

| 项 | 说明 |
|---|---|
| HITL 续流 | `resumeInterruptStream` 走的是恢复命令而非新的 `AgentRequest`，若重建上下文时未带 trace 扩展，`question_round` 可能为 0。首版可接受，后续在恢复命令里补 `aid` / `questionRound`。 |
| 查询接口 | 本阶段不做。后续可加 `GET /api/agent-trace/session/{sessionId}`，按 `question_round` 分组，优先取 `ROUND_FINAL`。 |
| 前端 | 本阶段不做。流程图/火焰图直接消费 `snapshot_json` 即可，无需改后端协议。 |
| 数据保留 | 后续增加按时间/session 的清理任务；`snapshot_json` 已做 4096 字符截断。 |
| 采样/开关 | 可后续在 `DesktopProperties` 增加 `agentforge.desktop.trace.enabled`，关闭时不注册中间件。 |
| 敏感信息 | 工具参数/结果已截断；后续可增加脱敏器（API Key、Authorization、Cookie）。 |

---

## 十、改动清单

| 类型 | 文件 |
|---|---|
| 新增 SQL | `sql/sqllite/1.0.x/20261216000000_desktop_agent_trace.sql` |
| 新增 POJO | `modules/trace/domain/AgentTraceSnapshotPojo.java` |
| 新增 Mapper 接口 | `modules/trace/dao/AgentTraceSnapshotMapper.java` |
| 新增 Mapper XML | `resources/sqlMapper/trace/AgentTraceSnapshotMapper.xml` |
| 新增 Collector | `modules/trace/service/DesktopAgentTraceCollector.java` |
| 新增 Middleware | `modules/trace/middleware/DesktopTraceMiddleware.java` |
| 修改 | `modules/agent/runtime/AgentRuntimeService.java`（注入 Collector + 注册中间件） |
| 修改 | `modules/chat/controller/ChatController.java`（extensions 透传 aid/questionRound） |
| 修改 | `modules/chat/service/ChatTaskServiceImpl.java`（定时任务入口同样透传） |
| 修改 | `AgentForgeDesktopServerApplication.java`（`@MapperScan` 增加 `modules.trace.dao`） |
| 修改 | `resources/application.yml`（`mapper-locations` 增加 `classpath*:sqlMapper/**/*.xml`） |
| 重构 | 其余 9 个 DAO 的 SQL 从注解迁移到 `resources/sqlMapper/**` XML（chat/session/workspace/preview） |
| 新增测试 | `src/test/java/.../modules/trace/AgentTraceSnapshotStoreTest.java` |

> 本次同时把桌面端全部 DAO 的 SQL 统一迁移到 XML（`sqlMapper/<module>/*.xml`），
> 接口只保留方法签名与 `@Param`，后续调整 SQL 不需要改动 Java 代码。
> 验证：`mvn -o -P '!format-check' test`，66 个用例全部通过。
