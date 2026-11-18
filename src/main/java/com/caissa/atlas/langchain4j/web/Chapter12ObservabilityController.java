package com.caissa.atlas.langchain4j.web;

import com.caissa.atlas.langchain4j.observability.MetricsChatModelListener;
import dev.langchain4j.model.chat.ChatModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 教程章节 12：Observability / Logging。
 *
 * <p>三条可观测路径：</p>
 * <ol>
 *   <li>{@code logRequests / logResponses}（模型构建期开关）：最轻，打印原始 HTTP 报文，仅适合本地排障；</li>
 *   <li>{@code ChatModelListener}（本工程采用）：结构化钩子，可统计耗时、token、错误、工具调用；</li>
 *   <li>Micrometer / OpenTelemetry：把上述指标接进监控系统（教程给出 Micrometer 集成示例）。</li>
 * </ol>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/observability</p>
 */
@RestController
@RequestMapping("/api/observability")
public class Chapter12ObservabilityController {

    private final MetricsChatModelListener metrics;
    private final ChatModel chatModel;

    public Chapter12ObservabilityController(MetricsChatModelListener metrics, ChatModel chatModel) {
        this.metrics = metrics;
        this.chatModel = chatModel;
    }

    /** 触发一次真实调用，便于观察指标变化。 */
    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody PromptRequest request) {
        long start = System.currentTimeMillis();
        String answer = chatModel.chat(request.prompt());
        return Map.of("answer", answer, "clientSideLatencyMs", System.currentTimeMillis() - start);
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return metrics.snapshot();
    }

    @PostMapping("/reset")
    public Map<String, Object> reset() {
        metrics.reset();
        return Map.of("reset", true);
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "Observability",
                "docs", "https://docs.langchain4j.dev/tutorials/observability",
                "hooks", List.of("ChatModelListener#onRequest", "ChatModelListener#onResponse", "ChatModelListener#onError"),
                "endpoints", List.of("POST /api/observability/chat", "GET /api/observability/stats", "POST /api/observability/reset"),
                "note", "log-requests/log-responses 见 application.yml 的 langchain4j.open-ai.chat-model 配置");
    }

    public record PromptRequest(String prompt) {
    }
}
