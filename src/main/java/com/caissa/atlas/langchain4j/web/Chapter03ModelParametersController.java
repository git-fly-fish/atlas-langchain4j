package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 3：Model Parameters。
 *
 * <p>演示如何按请求粒度控制模型参数。关键结论：</p>
 * <ul>
 *   <li>参数可在<b>模型构建期</b>固定（见 {@code application.yml}），也可在<b>请求期</b>用
 *       {@code ChatRequestParameters} 覆盖（见第 1 章 {@code /request}）；</li>
 *   <li>{@code temperature} 越低输出越确定，适合抽取/分类；越高越发散，适合创意；</li>
 *   <li>{@code maxTokens} 限制输出长度，{@code stop} 命中即截断；</li>
 *   <li>{@code logRequests / logResponses} 打开可打印完整请求响应，线上注意脱敏。</li>
 * </ul>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/model-parameters</p>
 */
@RestController
@RequestMapping("/api/model-parameters")
public class Chapter03ModelParametersController {

    private final String baseUrl;
    private final String apiKey;
    private final String defaultModelName;

    public Chapter03ModelParametersController(
            @Value("${langchain4j.open-ai.chat-model.base-url}") String baseUrl,
            @Value("${langchain4j.open-ai.chat-model.api-key}") String apiKey,
            @Value("${langchain4j.open-ai.chat-model.model-name}") String defaultModelName) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.defaultModelName = defaultModelName;
    }

    /**
     * 用指定的参数即时构建一个 ChatModel 并调用。
     * 演示「同一套代码、不同参数组合」的对比实验，例如 temperature=0 vs 1.5。
     */
    @PostMapping("/run")
    public Map<String, Object> run(@RequestBody ParameterRequest request) {
        OpenAiChatModel.OpenAiChatModelBuilder builder = OpenAiChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(request.modelName() == null ? defaultModelName : request.modelName())
                .logRequests(Boolean.TRUE.equals(request.logRequests()))
                .logResponses(Boolean.TRUE.equals(request.logResponses()))
                .timeout(Duration.ofSeconds(request.timeoutSeconds() == null ? 60 : request.timeoutSeconds()))
                .maxRetries(request.maxRetries() == null ? 2 : request.maxRetries());

        if (request.temperature() != null) {
            builder.temperature(request.temperature());
        }
        if (request.topP() != null) {
            builder.topP(request.topP());
        }
        if (request.maxTokens() != null) {
            builder.maxTokens(request.maxTokens());
        }
        if (request.frequencyPenalty() != null) {
            builder.frequencyPenalty(request.frequencyPenalty());
        }
        if (request.presencePenalty() != null) {
            builder.presencePenalty(request.presencePenalty());
        }
        if (request.stop() != null && !request.stop().isEmpty()) {
            builder.stop(request.stop());
        }

        ChatModel model = builder.build();
        String answer = model.chat(request.prompt());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", answer);
        body.put("appliedParameters", describe(request));
        return body;
    }

    /** 参数清单与推荐取值，供快速查阅。 */
    @GetMapping("/info")
    public Map<String, Object> info() {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("modelName", "模型标识；本工程由 LLM_MODEL_NAME 环境变量注入，默认 " + defaultModelName);
        params.put("temperature", "0~2。抽取/分类/代码用 0~0.3；创意文案用 0.8~1.2");
        params.put("topP", "核采样，与 temperature 二选一，通常只用其一");
        params.put("maxTokens", "输出上限，防止超长与费用失控");
        params.put("stop", "停止词列表，命中即截断输出");
        params.put("frequencyPenalty", "( -2, 2 )，抑制重复用词");
        params.put("presencePenalty", "( -2, 2 )，鼓励引入新话题");
        params.put("maxRetries", "网络/限流失败的重试次数，默认 2");
        params.put("timeout", "单次请求超时，默认 60s");
        params.put("logRequests / logResponses", "调试用；线上会打印用户数据，需谨慎");
        return Map.of(
                "chapter", "Model Parameters",
                "docs", "https://docs.langchain4j.dev/tutorials/model-parameters",
                "parameters", params,
                "endpoint", "POST /api/model-parameters/run");
    }

    private Map<String, Object> describe(ParameterRequest request) {
        Map<String, Object> applied = new LinkedHashMap<>();
        applied.put("modelName", request.modelName() == null ? defaultModelName : request.modelName());
        applied.put("temperature", request.temperature());
        applied.put("topP", request.topP());
        applied.put("maxTokens", request.maxTokens());
        applied.put("stop", request.stop());
        applied.put("frequencyPenalty", request.frequencyPenalty());
        applied.put("presencePenalty", request.presencePenalty());
        applied.put("timeoutSeconds", request.timeoutSeconds());
        applied.put("maxRetries", request.maxRetries());
        applied.put("logRequests", request.logRequests());
        applied.put("logResponses", request.logResponses());
        return applied;
    }

    public record ParameterRequest(String prompt,
                                   String modelName,
                                   Double temperature,
                                   Double topP,
                                   Integer maxTokens,
                                   List<String> stop,
                                   Double frequencyPenalty,
                                   Double presencePenalty,
                                   Integer timeoutSeconds,
                                   Integer maxRetries,
                                   Boolean logRequests,
                                   Boolean logResponses) {
    }
}
