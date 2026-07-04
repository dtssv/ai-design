package com.aicopilot.api.entity;

import com.aicopilot.api.common.base.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("conversations")
public class Conversation extends BaseEntity {

    private Long workspaceId;
    private String title;
    /** 生成模式: prototype/development */
    private String generationMode;
    private String modelProvider;
    /** Key来源: platform/personal/team */
    private String apiKeySource;
    private Long apiKeyId;
    /** 对话上下文摘要（滚动压缩，避免超Token） */
    private String contextSummary;
    /** 项目结构化记忆（架构、阶段计划、文件索引） */
    private String projectMemory;
    private Long createdBy;
}