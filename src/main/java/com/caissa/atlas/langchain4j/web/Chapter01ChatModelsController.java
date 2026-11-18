package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 教程章节 1：Chat and Language Models（低层 API）。
 *
 * <p>演示 {@link ChatModel} 的三种调用粒度：字符串简写、消息列表、完整 ChatRequest，
 * 以及多轮无状态对话、多模态输入与异步调用。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/chat-and-language-models</p>
 */
@RestController
@RequestMapping("/api/chat-models")
public class Chapter01ChatModelsController {

    private final ChatModel chatModel;

    public Chapter01ChatModelsController(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    /** 最简形式：只传一段文本，内部自动包装为 UserMessage。 */
    @PostMapping("/simple")
    public Map<String, Object> simple(@RequestBody SimpleRequest request) {
        String answer = chatModel.chat(request.text());
        return Map.of("answer", answer);
    }

    /** 消息列表形式：SystemMessage + UserMessage 组合。 */
    @PostMapping("/messages")
    public Map<String, Object> messages(@RequestBody SimpleRequest request) {
        List<ChatMessage> messages = List.of(
                SystemMessage.from("You are a concise Java architect. Answer in Chinese, at most 3 sentences."),
                UserMessage.from(request.text()));
        ChatResponse response = chatModel.chat(messages);
        return Map.of("answer", response.aiMessage().text());
    }

    /**
     * 完整 ChatRequest 形式：可覆盖模型名、温度、最大输出 token 等参数。
     * 这是 {@code langchain4j} 中控制单次请求参数最灵活的方式。
     */
    @PostMapping("/request")
    public Map<String, Object> fullRequest(@RequestBody FullRequest request) {
        ChatRequestParameters parameters = ChatRequestParameters.builder()
                .modelName(request.modelName())
                .temperature(request.temperature())
                .maxOutputTokens(request.maxOutputTokens())
                .build();

        ChatRequest chatRequest = ChatRequest.builder()
                .messages(
                        SystemMessage.from("You are a senior Java architect."),
                        UserMessage.from(request.text()))
                .parameters(parameters)
                .build();

        ChatResponse response = chatModel.chat(chatRequest);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", response.aiMessage().text());
        body.put("modelName", response.metadata().modelName());
        body.put("finishReason", String.valueOf(response.metadata().finishReason()));
        body.put("tokenUsage", response.metadata().tokenUsage());
        return body;
    }

    /**
     * 多轮对话（无状态演示）。
     *
     * <p>ChatModel 本身不保存上下文，需要调用方把完整历史一起传回。
     * 需要模型侧记忆时见第 2 章 {@code /api/chat-memory}。</p>
     */
    @PostMapping("/multi-turn")
    public Map<String, Object> multiTurn(@RequestBody MultiTurnRequest request) {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from("You are a helpful assistant. Reply in Chinese."));
        for (Turn turn : request.turns()) {
            if ("user".equalsIgnoreCase(turn.role())) {
                messages.add(UserMessage.from(turn.text()));
            } else {
                messages.add(AiMessage.from(turn.text()));
            }
        }
        messages.add(UserMessage.from(request.question()));

        ChatResponse response = chatModel.chat(messages);
        return Map.of("answer", response.aiMessage().text(), "messageCount", messages.size());
    }

    /**
     * 多模态输入：文本 + 图片 URL 一起送给支持视觉的模型。
     * DeepSeek 等纯文本端点会报错，属于预期行为，可切换到支持视觉的模型验证。
     */
    @PostMapping("/multimodal")
    public Map<String, Object> multimodal(@RequestBody MultimodalRequest request) {
        UserMessage userMessage = UserMessage.from(
                TextContent.from(request.text()),
                ImageContent.from(request.imageUrl()));
        ChatResponse response = chatModel.chat(userMessage);
        return Map.of("answer", response.aiMessage().text());
    }

    /** 异步调用：返回 CompletableFuture，由 MVC 异步派发线程完成响应。 */
    @PostMapping("/async")
    public CompletableFuture<Map<String, Object>> async(@RequestBody SimpleRequest request) {
        return chatModel.chatAsync(request.text())
                .thenApply(answer -> Map.<String, Object>of("answer", answer, "async", true));
    }

    /** 章节自检说明，方便对照教程与代码。 */
    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "Chat and Language Models",
                "docs", "https://docs.langchain4j.dev/tutorials/chat-and-language-models",
                "endpoints", List.of("POST /api/chat-models/simple",
                        "POST /api/chat-models/messages",
                        "POST /api/chat-models/request",
                        "POST /api/chat-models/multi-turn",
                        "POST /api/chat-models/multimodal",
                        "POST /api/chat-models/async"),
                "note", "ChatModel 无状态；上下文管理见 /api/chat-memory");
    }

    // ---------- 请求体 ----------

    public record SimpleRequest(String text) {
    }

    public record FullRequest(String text, String modelName, Double temperature, Integer maxOutputTokens) {
    }

    public record Turn(String role, String text) {
    }

    public record MultiTurnRequest(List<Turn> turns, String question) {
    }

    public record MultimodalRequest(String text, String imageUrl) {
    }
}
