-- 增量迁移：为 conversations 表添加 project_memory 字段
-- 已有数据库执行此脚本即可，新库直接使用 schema.sql

ALTER TABLE conversations
    ADD COLUMN IF NOT EXISTS project_memory JSON COMMENT '项目结构化记忆（架构/阶段/文件索引）' AFTER context_summary;
