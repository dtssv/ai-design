package com.aicopilot.api.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aicopilot.api.dto.ai.ModelTier;
import com.aicopilot.api.entity.SystemConfig;
import com.aicopilot.api.mapper.SystemConfigMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;

/**
 * 系统配置读取 — 模型档位与平台 model_name 映射。
 */
@Service
@RequiredArgsConstructor
public class SystemConfigService {

    private final SystemConfigMapper systemConfigMapper;

    @Value("${ai.models.fast:gemini-2.0-flash}")
    private String defaultFastModel;

    @Value("${ai.models.multimodal:gemini-2.0-flash}")
    private String defaultMultimodalModel;

    @Value("${ai.models.premium:gpt-4o}")
    private String defaultPremiumModel;

    public String getModelName(ModelTier tier) {
        String configKey = switch (tier) {
            case FAST -> "ai_model_fast";
            case MULTIMODAL -> "ai_model_multimodal";
            case PREMIUM -> "ai_model_premium";
        };
        String defaultValue = switch (tier) {
            case FAST -> defaultFastModel;
            case MULTIMODAL -> defaultMultimodalModel;
            case PREMIUM -> defaultPremiumModel;
        };
        SystemConfig config = systemConfigMapper.selectOne(
                new LambdaQueryWrapper<SystemConfig>().eq(SystemConfig::getConfigKey, configKey));
        if (config == null || config.getConfigValue() == null || config.getConfigValue().isBlank()) {
            return defaultValue;
        }
        return config.getConfigValue().trim();
    }
}
