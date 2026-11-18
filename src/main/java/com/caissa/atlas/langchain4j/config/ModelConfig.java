package com.caissa.atlas.langchain4j.config;

import com.caissa.atlas.langchain4j.support.LazyEmbeddingModel;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.router.ChatModelRoutingResult;
import dev.langchain4j.model.chat.router.RoutingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.http.client.jdk.JdkHttpClientBuilder;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Duration;

/**
 * 模型层装配（对应教程：chat-and-language-models / embedding-stores / model-routing / model-parameters）。
 *
 * <p>约定：ChatModel / StreamingChatModel / ImageModel / DecisionModel 等默认由
 * langchain4j-open-ai-spring-boot-starter 依据 {@code langchain4j.open-ai.*} 配置自动创建；
 * 这里只补充自动配置覆盖不到的部分：</p>
 * <ul>
 *   <li>本地向量模型（无需 API Key，供 RAG / 分类 / 向量库章节使用）</li>
 *   <li>多模型路由（Model Routing 章节）</li>
 * </ul>
 */
@Configuration
public class ModelConfig {

    /**
     * 主 ChatModel（Observability 章节：显式挂载 {@code ChatModelListener}）。
     *
     * <p>starter 自动配置创建的模型无法挂监听器，因此这里自行构建并标记 {@code @Primary}；
     * 自动配置声明为 {@code @ConditionalOnMissingBean}，会因本 Bean 存在而让位。
     * 监听器是横切能力：所有章节的调用都会经过它，指标统一在此汇总。</p>
     */
    @Bean
    @Primary
    public ChatModel chatModel(
            com.caissa.atlas.langchain4j.observability.MetricsChatModelListener metricsListener,
            @Value("${langchain4j.open-ai.chat-model.base-url}") String baseUrl,
            @Value("${langchain4j.open-ai.chat-model.api-key}") String apiKey,
            @Value("${langchain4j.open-ai.chat-model.model-name}") String modelName,
            @Value("${langchain4j.open-ai.chat-model.temperature:0.7}") Double temperature,
            @Value("${langchain4j.open-ai.chat-model.log-requests:false}") Boolean logRequests,
            @Value("${langchain4j.open-ai.chat-model.log-responses:false}") Boolean logResponses) {
        return OpenAiChatModel.builder()
                .httpClientBuilder(new JdkHttpClientBuilder())
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(temperature)
                .timeout(Duration.ofSeconds(90))
                .logRequests(logRequests)
                .logResponses(logResponses)
                .listeners(metricsListener)
                .build();
    }

    /**
     * 向量模型：本地 ONNX 优先，失败自动降级为哈希向量。
     * 标记 {@code @Primary}，避免与 starter 自动创建的 OpenAI EmbeddingModel（DeepSeek 等端点通常不支持）
     * 在按类型注入时产生歧义。
     */
    @Bean
    @Primary
    public EmbeddingModel embeddingModel() {
        return new LazyEmbeddingModel();
    }

    /**
     * 流式模型（对应教程：response-streaming）。
     *
     * <p>与 {@link ChatModel} 是不同接口：流式模型不提供同步 {@code chat} 返回值，
     * 结果通过 {@code StreamingChatResponseHandler} 回调逐 token 送达。</p>
     */
    @Bean
    @Primary
    public StreamingChatModel streamingChatModel(
            @Value("${langchain4j.open-ai.chat-model.base-url}") String baseUrl,
            @Value("${langchain4j.open-ai.chat-model.api-key}") String apiKey,
            @Value("${langchain4j.open-ai.chat-model.model-name}") String modelName,
            @Value("${langchain4j.open-ai.chat-model.temperature:0.7}") Double temperature) {
        return OpenAiStreamingChatModel.builder()
                .httpClientBuilder(new JdkHttpClientBuilder())
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(temperature)
                .timeout(Duration.ofSeconds(60))
                .build();
    }

    /**
     * 备用 ChatModel：用于演示「同一套代码切换不同模型 / 参数」。
     *
     * <p>生产上常见做法是给便宜模型配低 temperature、给主力模型配完整参数；
     * 这里两个模型共用同一 OpenAI 兼容端点，仅模型名与温度不同。</p>
     */
    @Bean("cheapChatModel")
    public ChatModel cheapChatModel(
            @Value("${langchain4j.open-ai.chat-model.base-url}") String baseUrl,
            @Value("${langchain4j.open-ai.chat-model.api-key}") String apiKey,
            @Value("${app.models.cheap-model-name:${LLM_MODEL_NAME:deepseek-chat}}") String modelName) {
        return OpenAiChatModel.builder()
                .httpClientBuilder(new JdkHttpClientBuilder())
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(0.0)
                .timeout(Duration.ofSeconds(60))
                .build();
    }

    /**
     * 路由模型（Model Routing 章节）。
     *
     * <p>按路由键把请求分发给不同 ChatModel。默认路由为 {@code default}（主力模型），
     * 另注册 {@code cheap}（低成本、零温度）用于简单任务。</p>
     */
    @Bean
    public RoutingChatModel routingChatModel(ChatModel chatModel,
                                             @org.springframework.beans.factory.annotation.Qualifier("cheapChatModel") ChatModel cheapChatModel) {
        return RoutingChatModel.builder()
                // router 必填：这里读调用方通过 listenerAttributes 传入的路由键，缺省走 default
                .router(request -> {
                    Object routeKey = request.options() == null
                            ? null
                            : request.options().listenerAttributes().get(RoutingChatModel.ROUTE_ATTRIBUTE);
                    if (routeKey == null || routeKey.toString().isBlank()) {
                        return ChatModelRoutingResult.defaultRoute();
                    }
                    return ChatModelRoutingResult.route(routeKey.toString());
                })
                .route("default", "综合任务、代码与长文本推理", chatModel)
                .route("cheap", "简单问答、分类、改写、摘要", cheapChatModel)
                .defaultRoute("default")
                .build();
    }
}
