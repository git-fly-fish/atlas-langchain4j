package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.UserMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 教程章节 4：Response Streaming。
 *
 * <p>两种流式用法：</p>
 * <ol>
 *   <li><b>低层</b>：{@link StreamingChatModel#chat(String, StreamingChatResponseHandler)}，
 *       逐 token 回调，直接对接 SSE 推给前端；</li>
 *   <li><b>AI Service 层</b>：返回 {@link TokenStream}，提供
 *       onPartialResponse / onRetrieved / onToolExecuted / onCompleteResponse / onError 全生命周期回调，
 *       还支持 {@code ignoreErrors} 与中途取消。</li>
 * </ol>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/response-streaming</p>
 */
@RestController
@RequestMapping("/api/streaming")
public class Chapter04StreamingController {

    private static final Logger log = LoggerFactory.getLogger(Chapter04StreamingController.class);

    private final StreamingChatModel streamingChatModel;
    private final StreamingAssistant streamingAssistant;

    public Chapter04StreamingController(StreamingChatModel streamingChatModel) {
        this.streamingChatModel = streamingChatModel;
        this.streamingAssistant = AiServices.builder(StreamingAssistant.class)
                .streamingChatModel(streamingChatModel)
                .build();
    }

    /** 方案一：SSE 逐 token 推送。用 curl -N 可看到实时输出。 */
    @PostMapping(value = "/sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sse(@RequestBody StreamRequest request) {
        SseEmitter emitter = new SseEmitter(TimeUnit.MINUTES.toMillis(5));
        streamingChatModel.chat(request.prompt(), new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String partialResponse) {
                try {
                    emitter.send(SseEmitter.event().data(partialResponse));
                } catch (IOException e) {
                    log.debug("SSE 客户端已断开: {}", e.toString());
                    emitter.complete();
                }
            }

            @Override
            public void onCompleteResponse(ChatResponse completeResponse) {
                try {
                    emitter.send(SseEmitter.event().name("done")
                            .data(String.valueOf(completeResponse.metadata().finishReason())));
                } catch (IOException ignored) {
                    // 客户端已断开，无需处理
                }
                emitter.complete();
            }

            @Override
            public void onError(Throwable error) {
                emitter.completeWithError(error);
            }
        });
        return emitter;
    }

    /**
     * 方案二：TokenStream 全生命周期回调。
     *
     * <p>非流式接口下做同步聚合，便于查看每个回调的触发顺序与最终统计。</p>
     */
    @PostMapping("/token-stream")
    public Map<String, Object> tokenStream(@RequestBody StreamRequest request) throws InterruptedException {
        StringBuilder buffer = new StringBuilder();
        CountDownLatch latch = new CountDownLatch(1);
        Map<String, Object> result = new LinkedHashMap<>();
        List<Long> tokenTimestamps = new java.util.ArrayList<>();

        TokenStream tokenStream = streamingAssistant.chat(request.prompt());
        tokenStream
                .onPartialResponse(token -> {
                    buffer.append(token);
                    tokenTimestamps.add(System.currentTimeMillis());
                })
                .onCompleteResponse(chatResponse -> {
                    result.put("finishReason", String.valueOf(chatResponse.metadata().finishReason()));
                    result.put("tokenUsage", chatResponse.metadata().tokenUsage());
                    latch.countDown();
                })
                .onError(error -> {
                    result.put("error", error.toString());
                    latch.countDown();
                })
                .start();

        boolean finished = latch.await(2, TimeUnit.MINUTES);
        result.put("finished", finished);
        result.put("answer", buffer.toString());
        result.put("chunkCount", tokenTimestamps.size());
        return result;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "Response Streaming",
                "docs", "https://docs.langchain4j.dev/tutorials/response-streaming",
                "endpoints", List.of("POST /api/streaming/sse  (text/event-stream)",
                        "POST /api/streaming/token-stream"),
                "note", "本版本 TokenStream 无 cancel() 方法；中断生成请使用低层 StreamingChatModel 并在收到客户端断开时停止消费。",
                "tip", "curl -N -X POST -H 'Content-Type: application/json' -d '{\"prompt\":\"写一段100字简介\"}' http://localhost:8081/api/streaming/sse");
    }

    public record StreamRequest(String prompt) {
    }

    /** AI Service 返回 TokenStream 的声明式接口。 */
    public interface StreamingAssistant {

        @SystemMessage("You are a concise assistant. Reply in Chinese.")
        TokenStream chat(@UserMessage String message);
    }
}
