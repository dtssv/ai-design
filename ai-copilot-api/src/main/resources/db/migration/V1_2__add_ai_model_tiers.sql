-- 增量迁移：AI 模型档位配置
INSERT INTO system_configs (config_key, config_value, description) VALUES
('ai_model_fast', 'gemini-2.0-flash', '快速模型（简单任务）'),
('ai_model_multimodal', 'gemini-2.0-flash', '多模态模型（图片/视频）'),
('ai_model_premium', 'gpt-4o', '高端模型（复杂任务）')
ON DUPLICATE KEY UPDATE config_value = VALUES(config_value);
