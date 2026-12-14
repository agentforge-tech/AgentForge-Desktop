-- 2026.12.14：会话渠道类别，区分普通对话与定时任务执行会话。
-- 0 = 正常对话（左侧会话列表展示）；1 = 定时任务（后台运行，不在左侧列表展示）。

ALTER TABLE ai_agent_session ADD COLUMN channel_type INTEGER NOT NULL DEFAULT 0;
