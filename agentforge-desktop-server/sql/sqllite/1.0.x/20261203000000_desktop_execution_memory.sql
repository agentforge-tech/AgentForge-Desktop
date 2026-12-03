-- 执行维度 Agent 记忆快照。
--
-- 背景：ai_agent_memory 的唯一键是会话 UUID，同一会话多次执行会覆盖同一行，
-- 导致「历史某次对话那时的记忆状态」不可追溯，分支也只能靠 USER 轮次推断边界。
-- 本表按 (memory_id, execution_id) 追加记录，content 与 ai_agent_memory 完全同构。
CREATE TABLE IF NOT EXISTS ai_agent_execution_memory (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    memory_id        TEXT    NOT NULL,
    execution_id     TEXT    NOT NULL,
    ai_message_id    INTEGER          DEFAULT NULL,
    boundary_seq_num INTEGER          DEFAULT NULL,
    state            TEXT    NOT NULL,
    message_count    INTEGER NOT NULL DEFAULT 0,
    content          TEXT    NOT NULL,
    create_time      TEXT    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 同一执行重复收口必须幂等：走 UPSERT，不产生重复行。
CREATE UNIQUE INDEX IF NOT EXISTS uk_exec_memory
    ON ai_agent_execution_memory(memory_id, execution_id);

-- 分支按 memory_id + boundary_seq_num 定位「第一个覆盖边界消息的执行」。
CREATE INDEX IF NOT EXISTS idx_exec_memory_boundary
    ON ai_agent_execution_memory(memory_id, boundary_seq_num);
