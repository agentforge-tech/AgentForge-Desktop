-- 网关模型自定义参数：为 af_model 增加 model_param 列。
-- 本文件是本次唯一新增的增量 SQL，不修改历史增量脚本。

-- 1) 模型参数（JSON 对象，与桌面端 modelParam 结构对齐）
--     为空表示由客户端按模型注册表推断；
--     当前支持 maxInputKTokens / maxOutputKTokens（单位 K）。
ALTER TABLE af_model
  ADD COLUMN model_param VARCHAR(500) DEFAULT NULL
  COMMENT '模型参数 JSON：{"maxInputKTokens":362,"maxOutputKTokens":16}，为空按注册表推断'
  AFTER supports_tool;
