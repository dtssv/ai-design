package com.aicopilot.api.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.aicopilot.api.dto.ai.GenerateRequest;
import com.aicopilot.api.dto.ai.ModelSelectionResult;
import com.aicopilot.api.dto.ai.ModelTier;
import com.aicopilot.api.entity.CodeSnapshot;
import com.aicopilot.api.entity.Conversation;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

/**
 * 任务驱动的模型自动选择。
 *
 * 规则：
 * 1. 含图片/视频 → 多模态模型
 * 2. 复杂任务 / Agent Loop → 高端模型
 * 3. 简单任务 / 轻量修复 → 快速模型
 * 4. 文本/Excel 等附件 → 工程侧先读取内容，再按任务复杂度选模型
 */
@Service
@RequiredArgsConstructor
public class ModelSelectionService {

    private final SystemConfigService systemConfigService;
    private final AttachmentContentService attachmentContentService;
    private final ObjectMapper objectMapper;

    public ModelSelectionResult select(GenerateRequest request, Conversation conversation,
            CodeSnapshot latestSnapshot, boolean fixMode, boolean useAgentLoop) {

        List<String> videoUrls = collectVideoUrls(request.getFileUrls());
        boolean hasImages = request.getImageUrls() != null && !request.getImageUrls().isEmpty();
        boolean hasVideos = !videoUrls.isEmpty();

        String extractedFileContent = attachmentContentService.extractTextContents(request.getFileUrls());

        ModelTier tier;
        if (hasImages || hasVideos) {
            tier = ModelTier.MULTIMODAL;
        } else if (useAgentLoop || isComplexTask(request, conversation, latestSnapshot, extractedFileContent)) {
            tier = ModelTier.PREMIUM;
        } else {
            tier = ModelTier.FAST;
        }

        // 复杂修复（大项目）仍用高端模型
        if (fixMode && tier == ModelTier.FAST && isLargeProject(latestSnapshot)) {
            tier = ModelTier.PREMIUM;
        }

        return ModelSelectionResult.builder()
                .tier(tier)
                .modelName(systemConfigService.getModelName(tier))
                .extractedFileContent(extractedFileContent)
                .videoUrls(videoUrls)
                .build();
    }

    private List<String> collectVideoUrls(List<String> fileUrls) {
        List<String> videos = new ArrayList<>();
        if (fileUrls == null) return videos;
        for (String url : fileUrls) {
            if (url != null && attachmentContentService.isVideoUrl(url)) {
                videos.add(url);
            }
        }
        return videos;
    }

    private boolean isComplexTask(GenerateRequest request, Conversation conversation,
            CodeSnapshot snapshot, String extractedFileContent) {
        String content = request.getContent();
        if (content != null && content.length() >= 150) return true;

        if (content != null) {
            String lower = content.toLowerCase();
            String[] keywords = {"多页面", "多个页面", "复杂", "管理系统", "后台", "dashboard",
                    "多个模块", "完整", "全套", "所有页面", "整个项目", "admin", "portal"};
            for (String kw : keywords) {
                if (lower.contains(kw)) return true;
            }
        }

        if (extractedFileContent != null && extractedFileContent.length() > 3000) {
            return true;
        }

        return isLargeProject(snapshot);
    }

    private boolean isLargeProject(CodeSnapshot snapshot) {
        if (snapshot == null || snapshot.getFiles() == null) return false;
        try {
            List<?> files = objectMapper.readValue(snapshot.getFiles(), List.class);
            return files.size() > 8;
        } catch (Exception e) {
            return false;
        }
    }
}
