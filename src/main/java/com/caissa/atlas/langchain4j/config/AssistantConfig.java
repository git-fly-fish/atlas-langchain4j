package com.caissa.atlas.langchain4j.config;

import com.caissa.atlas.langchain4j.assistant.ChatAssistant;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.jdk.JdkHttpClientBuilder;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AiServices 装配。
 *
 * <p>{@link ChatModel} 由 langchain4j-open-ai-spring-boot-starter 依据
 * {@code langchain4j.open-ai.chat-model.*} 配置自动创建，这里只负责把它绑定到声明式接口上。</p>
 */
@Configuration
public class AssistantConfig {

    /**
     * 显式提供 HTTP 客户端，使用 JDK HttpClient 实现。
     *
     * <p>langchain4j 1.24.0-beta34 的 starter 默认会用 Spring RestClient 装配 HttpClientBuilder，
     * 而该装配引用 {@code org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder}
     * （Spring Boot 3.4+ 才提供），与本工程使用的 Spring Boot 3.2.5 不兼容。
     * 自动配置中该装配 Bean 声明为 {@code @ConditionalOnMissingBean(name = "openAiChatModelHttpClientBuilder")}，
     * 且 {@code openAiChatModel} 以 {@code @Qualifier("openAiChatModelHttpClientBuilder")} 注入，
     * 因此这里用同名 Bean 覆盖为 JDK HttpClient 实现，即可在不动任何版本号的前提下正常启动。</p>
     */
    @Bean
    public HttpClientBuilder openAiChatModelHttpClientBuilder() {
        return new JdkHttpClientBuilder();
    }

    @Bean
    public ChatAssistant chatAssistant(ChatModel chatModel) {
        return AiServices.builder(ChatAssistant.class)
                .chatModel(chatModel)
                .build();
    }
}
