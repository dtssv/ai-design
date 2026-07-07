package com.aicopilot.api.dto.ai;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 自动模型选择结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModelSelectionResult {

    private ModelTier tier;
    private String modelName;
    /** 从可读附件中提取的文本内容（注入用户消息） */
    private String extractedFileContent;
    /** 视频附件 URL（走多模态模型） */
    @Builder.Default
    private List<String> videoUrls = new ArrayList<>();
}
