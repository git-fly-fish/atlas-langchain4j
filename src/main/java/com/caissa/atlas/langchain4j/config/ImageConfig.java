package com.caissa.atlas.langchain4j.config;

import dev.langchain4j.model.image.ImageModel;
import dev.langchain4j.model.openai.OpenAiImageModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 教程章节 11（image-models）的模型装配。
 *
 * <p>注意：文本模型供应商（如 DeepSeek）通常不提供图像生成能力，
 * 因此这里默认<b>不启用</b>，需要单独的图像模型服务（OpenAI DALL·E / 通义万相 / 智谱 CogView 等 OpenAI 兼容端点）。</p>
 *
 * <p>启用方式：设置环境变量后把 {@code app.image.enabled} 置为 true。</p>
 */
@Configuration
@ConditionalOnProperty(name = "app.image.enabled", havingValue = "true")
public class ImageConfig {

    private static final Logger log = LoggerFactory.getLogger(ImageConfig.class);

    @Bean
    public ImageModel imageModel(
            @Value("${app.image.base-url}") String baseUrl,
            @Value("${app.image.api-key}") String apiKey,
            @Value("${app.image.model-name:gpt-image-1}") String modelName,
            @Value("${app.image.size:1024x1024}") String size) {
        log.info("启用 ImageModel: {} @ {}", modelName, baseUrl);
        return OpenAiImageModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(modelName)
                .size(size)
                .timeout(Duration.ofSeconds(120))
                .maxRetries(1)
                .build();
    }
}
