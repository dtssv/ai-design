package com.aicopilot.api.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.aicopilot.api.dto.ai.ProjectMemory;
import com.aicopilot.api.entity.CodeSnapshot;
import com.aicopilot.api.entity.Conversation;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 项目记忆管理 — 解析/更新结构化记忆，构建精简上下文，支持分阶段 Agent Loop。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectMemoryService {

    private final ObjectMapper objectMapper;

    private static final String PLAN_START = "<<<AI_GENERATION_PLAN>>>";
    private static final String PLAN_END = "<<<END_AI_GENERATION_PLAN>>>";
    private static final String PHASE_STATUS_START = "<<<AI_PHASE_STATUS>>>";
    private static final String PHASE_STATUS_END = "<<<END_AI_PHASE_STATUS>>>";
    private static final String COMPLETE_MARKER = "<<<AI_GENERATION_COMPLETE>>>";

    /** 注入完整内容的文件数上限 */
    private static final int MAX_FULL_FILES = 10;
    /** 单文件内容字符上限 */
    private static final int MAX_FILE_CHARS = 6000;

    public ProjectMemory load(Conversation conversation) {
        if (conversation.getProjectMemory() == null || conversation.getProjectMemory().isBlank()) {
            return ProjectMemory.builder().build();
        }
        try {
            return objectMapper.readValue(conversation.getProjectMemory(), ProjectMemory.class);
        } catch (Exception e) {
            log.warn("解析 project_memory 失败，使用空记忆: {}", e.getMessage());
            return ProjectMemory.builder().build();
        }
    }

    public String serialize(ProjectMemory memory) {
        try {
            return objectMapper.writeValueAsString(memory);
        } catch (Exception e) {
            return "{}";
        }
    }

    /**
     * 从 AI 响应中解析生成计划并写入记忆
     */
    public void applyPlanFromResponse(ProjectMemory memory, String responseText) {
        String json = extractBlock(responseText, PLAN_START, PLAN_END);
        if (json == null) return;
        try {
            Map<String, Object> plan = objectMapper.readValue(json, new TypeReference<>() {});
            if (plan.get("architecture") != null) {
                memory.setArchitecture(String.valueOf(plan.get("architecture")));
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> phases = (List<Map<String, Object>>) plan.get("phases");
            if (phases != null && !phases.isEmpty()) {
                List<ProjectMemory.Phase> phaseList = new ArrayList<>();
                for (Map<String, Object> p : phases) {
                    phaseList.add(ProjectMemory.Phase.builder()
                            .id(((Number) p.getOrDefault("id", phaseList.size() + 1)).intValue())
                            .name(String.valueOf(p.get("name")))
                            .status(String.valueOf(p.getOrDefault("status", "pending")))
                            .files(toStringList(p.get("files")))
                            .summary(p.get("summary") != null ? String.valueOf(p.get("summary")) : null)
                            .build());
                }
                memory.setPhases(phaseList);
            }
            @SuppressWarnings("unchecked")
            List<String> decisions = (List<String>) plan.get("key_decisions");
            if (decisions != null) {
                memory.setKeyDecisions(new ArrayList<>(decisions));
            }
        } catch (Exception e) {
            log.warn("解析生成计划失败: {}", e.getMessage());
        }
    }

    /**
     * 从 AI 响应中更新阶段状态
     */
    public void applyPhaseStatus(ProjectMemory memory, String responseText) {
        String json = extractBlock(responseText, PHASE_STATUS_START, PHASE_STATUS_END);
        if (json == null) return;
        try {
            Map<String, Object> status = objectMapper.readValue(json, new TypeReference<>() {});
            int phaseId = ((Number) status.getOrDefault("phase_id", 0)).intValue();
            String phaseStatus = String.valueOf(status.getOrDefault("status", "completed"));
            String summary = status.get("summary") != null ? String.valueOf(status.get("summary")) : null;

            for (ProjectMemory.Phase phase : memory.getPhases()) {
                if (phase.getId() == phaseId) {
                    phase.setStatus(phaseStatus);
                    if (summary != null) phase.setSummary(summary);
                    break;
                }
            }
            // 自动将下一个 pending 阶段标为 in_progress
            boolean foundCurrent = false;
            for (ProjectMemory.Phase phase : memory.getPhases()) {
                if ("in_progress".equals(phase.getStatus())) {
                    foundCurrent = true;
                    break;
                }
            }
            if (!foundCurrent) {
                for (ProjectMemory.Phase phase : memory.getPhases()) {
                    if ("pending".equals(phase.getStatus())) {
                        phase.setStatus("in_progress");
                        break;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("解析阶段状态失败: {}", e.getMessage());
        }
    }

    /**
     * 根据合并后的文件列表更新文件索引
     */
    public void updateFileIndex(ProjectMemory memory, String filesJson) {
        if (filesJson == null || filesJson.isBlank()) return;
        try {
            List<Map<String, String>> files = objectMapper.readValue(
                    filesJson, new TypeReference<List<Map<String, String>>>() {});
            Map<String, ProjectMemory.FileEntry> indexMap = new LinkedHashMap<>();
            for (ProjectMemory.FileEntry existing : memory.getFileIndex()) {
                indexMap.put(existing.getPath(), existing);
            }
            for (Map<String, String> f : files) {
                String path = f.get("path");
                String content = f.getOrDefault("content", "");
                String lang = f.getOrDefault("language", "txt");
                int lines = content.isEmpty() ? 0 : content.split("\n").length;
                String summary = buildFileSummary(path, content, lang);
                indexMap.put(path, ProjectMemory.FileEntry.builder()
                        .path(path)
                        .summary(summary)
                        .language(lang)
                        .lines(lines)
                        .build());
            }
            memory.setFileIndex(new ArrayList<>(indexMap.values()));
        } catch (Exception e) {
            log.warn("更新文件索引失败: {}", e.getMessage());
        }
    }

    public void recordUserIntent(ProjectMemory memory, int turn, String userContent) {
        String intent = userContent.length() > 120 ? userContent.substring(0, 120) + "..." : userContent;
        memory.getUserIntents().add(ProjectMemory.UserIntent.builder()
                .turn(turn)
                .intent(intent)
                .status("in_progress")
                .build());
        // 保留最近 10 条意图
        if (memory.getUserIntents().size() > 10) {
            memory.setUserIntents(new ArrayList<>(memory.getUserIntents().subList(
                    memory.getUserIntents().size() - 10, memory.getUserIntents().size())));
        }
    }

    public boolean hasPlan(ProjectMemory memory) {
        return memory.getPhases() != null && !memory.getPhases().isEmpty();
    }

    public boolean isAllPhasesCompleted(ProjectMemory memory) {
        if (!hasPlan(memory)) return true;
        return memory.getPhases().stream().allMatch(p -> "completed".equals(p.getStatus()));
    }

    public ProjectMemory.Phase getCurrentPhase(ProjectMemory memory) {
        if (!hasPlan(memory)) return null;
        for (ProjectMemory.Phase p : memory.getPhases()) {
            if ("in_progress".equals(p.getStatus())) return p;
        }
        for (ProjectMemory.Phase p : memory.getPhases()) {
            if ("pending".equals(p.getStatus())) return p;
        }
        return null;
    }

    public int countPendingPhases(ProjectMemory memory) {
        if (!hasPlan(memory)) return 0;
        return (int) memory.getPhases().stream()
                .filter(p -> !"completed".equals(p.getStatus()))
                .count();
    }

    public boolean isGenerationComplete(String responseText) {
        return responseText.contains(COMPLETE_MARKER);
    }

    public boolean hasPlanInResponse(String responseText) {
        return responseText.contains(PLAN_START);
    }

    /**
     * 构建精简的项目记忆上下文（注入 system message）
     */
    public String buildMemoryContext(ProjectMemory memory) {
        if (memory == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("[项目记忆]\n");
        if (memory.getArchitecture() != null && !memory.getArchitecture().isBlank()) {
            sb.append("架构: ").append(memory.getArchitecture()).append("\n");
        }
        if (!memory.getKeyDecisions().isEmpty()) {
            sb.append("技术决策: ").append(String.join("; ", memory.getKeyDecisions())).append("\n");
        }
        if (hasPlan(memory)) {
            sb.append("\n## 生成计划进度\n");
            for (ProjectMemory.Phase p : memory.getPhases()) {
                sb.append("- [").append(p.getStatus()).append("] 阶段").append(p.getId())
                        .append(": ").append(p.getName());
                if (p.getFiles() != null && !p.getFiles().isEmpty()) {
                    sb.append(" (").append(String.join(", ", p.getFiles())).append(")");
                }
                if (p.getSummary() != null) sb.append(" — ").append(p.getSummary());
                sb.append("\n");
            }
        }
        if (!memory.getFileIndex().isEmpty()) {
            sb.append("\n## 文件索引（").append(memory.getFileIndex().size()).append(" 个文件）\n");
            for (ProjectMemory.FileEntry f : memory.getFileIndex()) {
                sb.append("- ").append(f.getPath());
                if (f.getSummary() != null) sb.append(": ").append(f.getSummary());
                sb.append("\n");
            }
        }
        if (!memory.getUserIntents().isEmpty()) {
            sb.append("\n## 用户需求历史\n");
            for (ProjectMemory.UserIntent ui : memory.getUserIntents()) {
                sb.append("- [").append(ui.getStatus()).append("] ").append(ui.getIntent()).append("\n");
            }
        }
        return sb.toString();
    }

    /**
     * 智能选择需要注入完整内容的文件（控制 token）
     */
    public String buildSelectiveCodeContext(CodeSnapshot snapshot, ProjectMemory memory,
            List<String> targetFiles, List<String> recentlyChanged) {
        if (snapshot == null || snapshot.getFiles() == null) return "";
        try {
            List<Map<String, String>> allFiles = objectMapper.readValue(
                    snapshot.getFiles(), new TypeReference<List<Map<String, String>>>() {});

            Set<String> fullContentPaths = selectFullContentPaths(allFiles, memory, targetFiles, recentlyChanged);

            StringBuilder sb = new StringBuilder();
            sb.append("[当前项目代码快照 v").append(snapshot.getVersion()).append("]\n");

            if (fullContentPaths.size() < allFiles.size()) {
                sb.append("（以下仅展示 ").append(fullContentPaths.size())
                        .append("/").append(allFiles.size())
                        .append(" 个相关文件的完整内容，其余见项目记忆文件索引）\n\n");
            } else {
                sb.append("请基于这些文件进行增量修改：\n\n");
            }

            for (Map<String, String> file : allFiles) {
                String path = file.get("path");
                if (fullContentPaths.contains(path)) {
                    String content = file.get("content");
                    if (content != null && content.length() > MAX_FILE_CHARS) {
                        content = content.substring(0, MAX_FILE_CHARS) + "\n// ... (内容已截断，完整版在快照中)";
                    }
                    sb.append("### ").append(path).append("\n");
                    sb.append("```").append(file.getOrDefault("language", "")).append("\n");
                    sb.append(content).append("\n```\n\n");
                }
            }
            return sb.toString();
        } catch (Exception e) {
            return "[当前项目代码快照]\n" + snapshot.getFiles();
        }
    }

    /**
     * 构建增强版对话摘要（结构化，保留意图和变更）
     */
    public String buildEnhancedSummary(String existingSummary, List<Map<String, String>> turnRecords) {
        StringBuilder sb = new StringBuilder();
        if (existingSummary != null && !existingSummary.isBlank()) {
            // 保留旧摘要最后 1500 字符
            String trimmed = existingSummary.length() > 1500
                    ? "...(更早历史已压缩)\n" + existingSummary.substring(existingSummary.length() - 1500)
                    : existingSummary;
            sb.append(trimmed).append("\n");
        }
        for (Map<String, String> record : turnRecords) {
            sb.append("- 轮次").append(record.get("turn")).append(" 用户: ").append(record.get("userIntent"));
            if (record.get("aiSummary") != null) {
                sb.append(" → AI: ").append(record.get("aiSummary"));
            }
            if (record.get("changedFiles") != null) {
                sb.append(" [").append(record.get("changedFiles")).append("]");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    /**
     * 从 assistant 响应提取纯文本说明（去掉代码块和标记）
     */
    public String extractExplanation(String responseText) {
        String text = responseText;
        text = removeBlock(text, PLAN_START, PLAN_END);
        text = removeBlock(text, PHASE_STATUS_START, PHASE_STATUS_END);
        text = text.replace(COMPLETE_MARKER, "");
        int codeStart = text.indexOf("<<<AI_CODE_OUTPUT>>>");
        if (codeStart > 0) text = text.substring(0, codeStart);
        text = text.replaceAll("```[\\s\\S]*?```", "[代码已生成]");
        return text.trim().length() > 300 ? text.trim().substring(0, 300) + "..." : text.trim();
    }

    // ==================== 内部工具 ====================

    private Set<String> selectFullContentPaths(List<Map<String, String>> allFiles,
            ProjectMemory memory, List<String> targetFiles, List<String> recentlyChanged) {
        Set<String> paths = new LinkedHashSet<>();
        Set<String> entryPatterns = Set.of("index.html", "main.tsx", "main.jsx", "App.tsx", "App.jsx", "app.js", "index.ts");

        // 1. 入口文件
        for (Map<String, String> f : allFiles) {
            String name = f.get("path");
            for (String entry : entryPatterns) {
                if (name.endsWith(entry)) paths.add(name);
            }
        }

        // 2. 当前阶段目标文件
        ProjectMemory.Phase current = getCurrentPhase(memory);
        if (current != null && current.getFiles() != null) {
            paths.addAll(current.getFiles());
        }

        // 3. 用户指定文件
        if (targetFiles != null) paths.addAll(targetFiles);

        // 4. 最近变更文件
        if (recentlyChanged != null) paths.addAll(recentlyChanged);

        // 5. 若仍不足，补充前 N 个文件
        for (Map<String, String> f : allFiles) {
            if (paths.size() >= MAX_FULL_FILES) break;
            paths.add(f.get("path"));
        }

        return paths;
    }

    private String buildFileSummary(String path, String content, String lang) {
        if (content == null || content.isBlank()) return "空文件";
        String[] lines = content.split("\n");
        // 提取前几行非空注释作为摘要
        StringBuilder hint = new StringBuilder();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("*")
                    || trimmed.startsWith("<!--")) {
                hint.append(trimmed.replaceAll("^[/\\*<!--]+|-->$", "").trim()).append(" ");
                if (hint.length() > 80) break;
            } else {
                break;
            }
        }
        if (hint.length() > 10) {
            return hint.toString().trim();
        }
        // 根据路径推断
        if (path.contains("/pages/") || path.contains("/Pages/")) {
            return "页面组件";
        }
        if (path.contains("/components/")) {
            return "UI 组件";
        }
        if (path.endsWith(".css")) {
            return "样式文件";
        }
        return lang + " 文件, " + lines.length + " 行";
    }

    private String extractBlock(String text, String start, String end) {
        int s = text.indexOf(start);
        int e = text.indexOf(end);
        if (s >= 0 && e > s) {
            return text.substring(s + start.length(), e).trim();
        }
        return null;
    }

    private String removeBlock(String text, String start, String end) {
        int s = text.indexOf(start);
        if (s < 0) return text;
        int e = text.indexOf(end);
        if (e < 0) return text.substring(0, s);
        return text.substring(0, s) + text.substring(e + end.length());
    }

    @SuppressWarnings("unchecked")
    private List<String> toStringList(Object obj) {
        if (obj == null) return List.of();
        if (obj instanceof List<?> list) {
            return list.stream().map(String::valueOf).collect(Collectors.toList());
        }
        return List.of();
    }
}
