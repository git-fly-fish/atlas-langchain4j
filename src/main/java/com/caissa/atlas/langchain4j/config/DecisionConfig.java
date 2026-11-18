package com.caissa.atlas.langchain4j.config;

import dev.langchain4j.model.decision.DecisionModel;
import dev.langchain4j.model.openai.OpenAiDecisionModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 决策模型装配（教程 23：Decision Services / Decision Models）。
 *
 * <p><b>为什么单独一个开关</b>：{@link OpenAiDecisionModel} 走的是 OpenAI 的决策端点
 * （一次请求提交多个「问题」，服务端直接返回 yes/no 概率、选项或量表），
 * 目前只有 OpenAI 官方模型支持；DeepSeek / 通义 等 OpenAI 兼容网关并不实现该端点。</p>
 *
 * <p>因此默认 {@code app.decision.enabled=false}，不装配 Bean，第 23 章相关接口会返回
 * 「未启用」的说明；配上真实 OpenAI Key 后把开关打开即可启用。</p>
 */
@Configuration
public class DecisionConfig {

    @Bean
    @ConditionalOnProperty(name = "app.decision.enabled", havingValue = "true")
    public DecisionModel decisionModel(
            @Value("${app.decision.base-url:https://api.openai.com/v1}") String baseUrl,
            @Value("${app.decision.api-key:${OPENAI_API_KEY:demo}}") String apiKey,
            @Value("${app.decision.model-name:gpt-4.1-mini}") String modelName) {
        return OpenAiDecisionModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(modelName)
                .timeout(Duration.ofSeconds(60))
                .maxRetries(1)
                .build();
    }
}
