package com.aicopilot.api.dto.ai;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 代码上下文选择参数 — 控制反馈修复轮次的智能文件加载策略
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CodeContextOptions {

    /** 是否为反馈修复模式 */
    @Builder.Default
    private boolean fixMode = false;

    /** 用户输入内容（用于解析提及的文件名） */
    private String userContent;

    /** 用户显式指定的目标文件 */
    @Builder.Default
    private List<String> targetFiles = new ArrayList<>();

    /** 当次 Agent Loop 内最近变更的文件 */
    @Builder.Default
    private List<String> recentlyChanged = new ArrayList<>();

    /** 上一轮对话变更的文件（来自 project_memory） */
    @Builder.Default
    private List<String> lastChangedFiles = new ArrayList<>();

    /** 沙箱预览错误（用于解析出错文件） */
    @Builder.Default
    private List<String> sandboxErrors = new ArrayList<>();

    /** 注入完整内容的最大文件数 */
    @Builder.Default
    private int maxFullFiles = 10;

    /** 修复模式下小项目阈值：文件数不超过此值时注入全部文件 */
    @Builder.Default
    private int smallProjectThreshold = 12;
}
