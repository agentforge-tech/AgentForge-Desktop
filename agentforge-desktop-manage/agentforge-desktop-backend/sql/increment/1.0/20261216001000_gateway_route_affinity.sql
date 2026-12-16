-- 网关缓存亲和路由：分组策略注释 + 会话亲和绑定表。
-- 本文件是本次唯一新增的增量 SQL，不修改历史增量脚本。

-- 1) 分组策略新增 3=CACHE_STICKY（仅更新注释，不改变存量数据）
ALTER TABLE af_group
  MODIFY COLUMN strategy TINYINT NOT NULL DEFAULT 2
  COMMENT '1=PRIORITY 2=ROUND_ROBIN 3=CACHE_STICKY';

-- 2) 网关默认请求超时调整为 5 分钟（仅改默认值，存量渠道配置不变）
ALTER TABLE af_channel
  ALTER COLUMN timeout_ms SET DEFAULT 300000;

-- 3) 会话亲和绑定：持久化「亲和键 → 渠道」，支撑进程重启恢复
CREATE TABLE IF NOT EXISTS af_route_affinity (
  id           BIGINT PRIMARY KEY AUTO_INCREMENT,
  affinity_key CHAR(32) NOT NULL COMMENT 'SHA-256 前 32 位，已包含 scope/group/model/seed',
  channel_id   BIGINT   NOT NULL COMMENT '当前绑定的渠道 ID',
  expire_at    DATETIME NOT NULL COMMENT '滑动过期时间，每次命中向后顺延',
  update_time  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_route_affinity_key (affinity_key),
  KEY idx_route_affinity_expire (expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模型路由会话亲和绑定（滑动 TTL）';
