-- 2026.12.15：会话级资源产物预览面板状态
CREATE TABLE IF NOT EXISTS ai_agent_session_preview (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id      TEXT NOT NULL,
    preview_content TEXT NOT NULL DEFAULT '{}',
    create_time     TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time     TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
