package com.caissa.atlas.langchain4j.observability;

import dev.langchain4j.model.chat.listener.ChatModelErrorContext;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelRequestContext;
import dev.langchain4j.model.chat.listener.ChatModelResponseContext;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 教程章节 12：Observability（可观测性）。
 *
 * <p>{@link ChatModelListener} 是框架级的横切钩子，三个回调覆盖一次模型调用的完整生命周期：</p>
 * <ul>
 *   <li>{@code onRequest}：请求发出前，可拿到消息、工具定义、参数与 {@code attributes}（跨回调上下文）；</li>
 *   <li>{@code onResponse}：拿到 {@link ChatResponse}，含 token 用量、finishReason、工具调用请求；</li>
 *   <li>{@code onError}：异常路径。</li>
 * </ul>
 *
 * <p>工程定位：这里统计的指标可直接对接 Micrometer / Prometheus；生产上还要做脱敏
 * （不要把完整 prompt 打进日志），并对耗时与 token 做分位数统计。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/observability</p>
 */
@Component
public class MetricsChatModelListener implements ChatModelListener {

    private static final Logger log = LoggerFactory.getLogger(MetricsChatModelListener.class);

    /** 跨回调传递起始时间的 key。 */
    private static final String START_NANOS = "startNanos";

    private final AtomicLong requestCount = new AtomicLong();
    private final AtomicLong errorCount = new AtomicLong();
    private final AtomicLong inputTokens = new AtomicLong();
    private final AtomicLong outputTokens = new AtomicLong();
    private final AtomicLong totalLatencyMs = new AtomicLong();
    private final List<Map<String, Object>> recentCalls = new ArrayList<>();

    @Override
    public void onRequest(ChatModelRequestContext context) {
        requestCount.incrementAndGet();
        context.attributes().put(START_NANOS, System.nanoTime());
        log.info("[LLM 请求] model={}, messages={}, tools={}",
                context.chatRequest().parameters() == null ? "-" : context.chatRequest().parameters().modelName(),
                context.chatRequest().messages().size(),
                context.chatRequest().toolSpecifications() == null ? 0 : context.chatRequest().toolSpecifications().size());
    }

    @Override
    public void onResponse(ChatModelResponseContext context) {
        ChatResponse response = context.chatResponse();
        TokenUsage usage = response.metadata() == null ? null : response.metadata().tokenUsage();
        long latencyMs = elapsedMs(context.attributes());

        if (usage != null) {
            inputTokens.addAndGet(usage.inputTokenCount() == null ? 0 : usage.inputTokenCount());
            outputTokens.addAndGet(usage.outputTokenCount() == null ? 0 : usage.outputTokenCount());
        }
        totalLatencyMs.addAndGet(latencyMs);

        log.info("[LLM 响应] latency={}ms, tokens in/out={}/{}, finishReason={}",
                latencyMs,
                usage == null ? "-" : usage.inputTokenCount(),
                usage == null ? "-" : usage.outputTokenCount(),
                response.metadata() == null ? "-" : response.metadata().finishReason());

        record(latencyMs, usage, null);
    }

    @Override
    public void onError(ChatModelErrorContext context) {
        errorCount.incrementAndGet();
        long latencyMs = elapsedMs(context.attributes());
        log.warn("[LLM 异常] latency={}ms, error={}", latencyMs, context.error().toString());
        record(latencyMs, null, context.error().getClass().getSimpleName() + ": " + context.error().getMessage());
    }

    public Map<String, Object> snapshot() {
        long calls = requestCount.get();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("requests", calls);
        body.put("errors", errorCount.get());
        body.put("inputTokens", inputTokens.get());
        body.put("outputTokens", outputTokens.get());
        body.put("avgLatencyMs", calls == 0 ? 0 : totalLatencyMs.get() / calls);
        body.put("recentCalls", recent());
        return body;
    }

    public void reset() {
        requestCount.set(0);
        errorCount.set(0);
        inputTokens.set(0);
        outputTokens.set(0);
        totalLatencyMs.set(0);
        synchronized (recentCalls) {
            recentCalls.clear();
        }
    }

    private void record(long latencyMs, TokenUsage usage, String error) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("time", java.time.LocalTime.now().withNano(0).toString());
        item.put("latencyMs", latencyMs);
        item.put("inputTokens", usage == null ? null : usage.inputTokenCount());
        item.put("outputTokens", usage == null ? null : usage.outputTokenCount());
        item.put("error", error);
        synchronized (recentCalls) {
            recentCalls.add(item);
            if (recentCalls.size() > 20) {
                recentCalls.remove(0);
            }
        }
    }

    private List<Map<String, Object>> recent() {
        synchronized (recentCalls) {
            return new ArrayList<>(recentCalls);
        }
    }

    private long elapsedMs(Map<Object, Object> attributes) {
        Object start = attributes.get(START_NANOS);
        if (!(start instanceof Long startNanos)) {
            return 0;
        }
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
