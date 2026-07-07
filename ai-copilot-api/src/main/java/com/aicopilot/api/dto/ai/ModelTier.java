package com.aicopilot.api.dto.ai;

/**
 * 模型档位 — 由任务特征自动选择，用户无需手动指定。
 */
public enum ModelTier {
    /** 快速模型：简单任务、轻量修复 */
    FAST,
    /** 多模态模型：图片、视频等视觉输入 */
    MULTIMODAL,
    /** 高端模型：复杂多页面生成、Agent Loop 分阶段任务 */
    PREMIUM
}
