-- Agent 链路追踪快照（桌面端本地记录，仅后端消费，前端暂不读取）。
--
-- 背景：Agent Core 的 AgentTraceMiddleware 会针对每个 ReAct Loop 产出 STEP 快照，
-- 在用户提问结束时产出 ROUND_FINAL 汇总快照。本表把快照落到本地 SQLite，
-- 用于事后再现一次运行的耗时、Token、工具调用与终态。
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
    snapshot_json       TEXT    NOT NULL,              -- 完整快照 JSON
    create_time         TEXT    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time         TEXT    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 应用层幂等键：同一会话 + 轮次 + step + 是否终态只保留一行。
CREATE UNIQUE INDEX IF NOT EXISTS uk_trace_snapshot
    ON ai_agent_trace_snapshot(memory_id, question_round, step, finished);

-- 按会话/轮次检索。
CREATE INDEX IF NOT EXISTS idx_trace_session_round
    ON ai_agent_trace_snapshot(memory_id, question_round);
