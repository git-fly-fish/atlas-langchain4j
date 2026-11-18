package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.UserMessage;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 教程章节 22：Non-blocking and Reactive。
 *
 * <p>三种异步形态，从底到高：</p>
 * <ol>
 *   <li><b>ChatModel.chatAsync</b>：返回 {@link CompletableFuture}，不占 Tomcat 线程；</li>
 *   <li><b>StreamingChatModel</b>：回调式流（onPartialResponse / onCompleteResponse / onError），
 *       与框架无关，可桥接成任何流类型；</li>
 *   <li><b>AI Service + Reactor</b>：接口直接返回 {@code Flux<String>} / {@code Mono}，
 *       由 {@code langchain4j-reactor} 的 SPI 适配器自动桥接，Controller 直接以 SSE 输出。</li>
 * </ol>
 *
 * <p>要点：流式链路上不要做阻塞调用（JDBC、同步 HTTP），否则会拖住事件循环线程；
 * 需要在流中调用阻塞能力时，用 {@code subscribeOn(Schedulers.boundedElastic())}。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/reactive</p>
 */
@RestController
@RequestMapping("/api/reactive")
public class Chapter22ReactiveController {

    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;

    public Chapter22ReactiveController(ChatModel chatModel, StreamingChatModel streamingChatModel) {
        this.chatModel = chatModel;
        this.streamingChatModel = streamingChatModel;
    }

    public interface FluxAssistant {

        @UserMessage("{{it}}")
        Flux<String> chat(String message);
    }

    /** 形态一：异步非阻塞单次调用，包成 Mono 返回。 */
    @PostMapping(value = "/async", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Map<String, Object>> async(@RequestBody PromptRequest request) {
        CompletableFuture<String> future = chatModel.chatAsync(request.prompt());
        return Mono.fromFuture(future)
                .<Map<String, Object>>map(answer -> Map.of("answer", answer))
                .timeout(Duration.ofSeconds(60));
    }

    /** 形态二：AI Service 直接返回 Flux，SSE 逐 token 推送。 */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> stream(@RequestBody PromptRequest request) {
        FluxAssistant assistant = AiServices.builder(FluxAssistant.class)
                .streamingChatModel(streamingChatModel)
                .build();
        return assistant.chat(request.prompt());
    }

    /** 形态三：底层 StreamingChatModel + Sinks 手工桥接，便于插入自定义处理。 */
    @PostMapping(value = "/stream-manual", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> streamManual(@RequestBody PromptRequest request) {
        Sinks.Many<String> sink = Sinks.many().unicast().onBackpressureBuffer();
        streamingChatModel.chat(request.prompt(), new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String partialResponse) {
                sink.tryEmitNext(partialResponse);
            }

            @Override
            public void onCompleteResponse(ChatResponse completeResponse) {
                sink.tryEmitComplete();
            }

            @Override
            public void onError(Throwable error) {
                sink.tryEmitError(error);
            }
        });
        return sink.asFlux();
    }

    public record PromptRequest(String prompt) {
    }
}
