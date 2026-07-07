package com.aicopilot.api.dto.ai;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 项目结构化记忆 — 跨轮次保持架构、阶段进度、文件索引，避免上下文超长时丢失关键信息。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectMemory {

    private int version = 1;
    /** 整体架构描述 */
    private String architecture;
    /** 分阶段生成计划 */
    @Builder.Default
    private List<Phase> phases = new ArrayList<>();
    /** 文件索引（路径 + 摘要，不含完整内容） */
    @Builder.Default
    private List<FileEntry> fileIndex = new ArrayList<>();
    /** 关键技术决策 */
    @Builder.Default
    private List<String> keyDecisions = new ArrayList<>();
    /** 用户意图历史 */
    @Builder.Default
    private List<UserIntent> userIntents = new ArrayList<>();
    /** 上一轮变更的文件路径（反馈修复时优先加载） */
    @Builder.Default
    private List<String> lastChangedFiles = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Phase {
        private int id;
        private String name;
        /** pending / in_progress / completed */
        private String status;
        @Builder.Default
        private List<String> files = new ArrayList<>();
        private String summary;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FileEntry {
        private String path;
        private String summary;
        private String language;
        private int lines;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserIntent {
        private int turn;
        private String intent;
        /** in_progress / completed */
        private String status;
    }
}
