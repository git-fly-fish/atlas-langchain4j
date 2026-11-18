package com.caissa.atlas.langchain4j.web;

import com.caissa.atlas.langchain4j.assistant.MemoryAssistant;
import com.caissa.atlas.langchain4j.support.JsonFileChatMemoryStore;
import com.caissa.atlas.langchain4j.support.SimpleTokenCountEstimator;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.memory.chat.TokenWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.AiServices;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 教程章节 2：Chat Memory。
 *
 * <p>三种记忆策略并列演示：</p>
 * <ol>
 *   <li><b>MessageWindowChatMemory</b>：按消息条数滑动窗口</li>
 *   <li><b>TokenWindowChatMemory</b>：按 token 数滑动窗口</li>
 *   <li><b>自定义 ChatMemoryStore 持久化</b>：进程重启后仍能续聊</li>
 * </ol>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/chat-memory</p>
 */
@RestController
@RequestMapping("/api/chat-memory")
public class Chapter02ChatMemoryController {

    private final ChatModel chatModel;
    private final JsonFileChatMemoryStore persistentStore;
    private final MemoryAssistant persistentAssistant;
    private final Map<String, ChatMemory> windowMemories = new ConcurrentHashMap<>();

    public Chapter02ChatMemoryController(ChatModel chatModel,
                                         @Value("${app.memory.dir:./data/chat-memory}") String memoryDir) {
        this.chatModel = chatModel;
        this.persistentStore = new JsonFileChatMemoryStore(Path.of(memoryDir));

        // 教程要点：AiServices + chatMemoryProvider + chatMemoryStore 三者组合即可实现「按 memoryId 持久化记忆」
        this.persistentAssistant = AiServices.builder(MemoryAssistant.class)
                .chatModel(chatModel)
                .chatMemoryProvider(memoryId -> MessageWindowChatMemory.builder()
                        .id(memoryId)
                        .maxMessages(20)
                        .chatMemoryStore(persistentStore)
                        .build())
                .build();
    }

    /** 方案一：按消息条数裁剪的滑动窗口。 */
    @PostMapping("/message-window")
    public Map<String, Object> messageWindow(@RequestBody MemoryChatRequest request) {
        ChatMemory memory = windowMemories.computeIfAbsent(request.memoryId(),
                id -> MessageWindowChatMemory.withMaxMessages(request.maxMessages()));

        memory.add(UserMessage.from(request.message()));
        ChatResponse chatResponse = chatModel.chat(memory.messages());
        ChatMessage reply = chatResponse.aiMessage();
        memory.add(reply);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", textOf(reply));
        body.put("messageCount", memory.messages().size());
        body.put("messages", memory.messages().stream().map(this::describe).toList());
        return body;
    }

    /** 方案二：按 token 数裁剪的滑动窗口（超出预算时从最旧的消息开始丢弃）。 */
    @PostMapping("/token-window")
    public Map<String, Object> tokenWindow(@RequestBody MemoryChatRequest request) {
        ChatMemory memory = windowMemories.computeIfAbsent("token:" + request.memoryId(),
                id -> TokenWindowChatMemory.withMaxTokens(request.maxTokens(), new SimpleTokenCountEstimator()));

        memory.add(UserMessage.from(request.message()));
        ChatResponse chatResponse = chatModel.chat(memory.messages());
        ChatMessage reply = chatResponse.aiMessage();
        memory.add(reply);

        SimpleTokenCountEstimator estimator = new SimpleTokenCountEstimator();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", textOf(reply));
        body.put("messageCount", memory.messages().size());
        body.put("estimatedTokens", estimator.estimateTokenCountInMessages(memory.messages()));
        body.put("maxTokens", request.maxTokens());
        body.put("messages", memory.messages().stream().map(this::describe).toList());
        return body;
    }

    /** 方案三：持久化记忆 —— memoryId 维度落盘到 JSON 文件，重启不丢。 */
    @PostMapping("/persistent")
    public Map<String, Object> persistent(@RequestBody MemoryChatRequest request) {
        String answer = persistentAssistant.chat(request.memoryId(), request.message());
        List<ChatMessage> history = persistentStore.getMessages(request.memoryId());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", answer);
        body.put("memoryId", request.memoryId());
        body.put("persistedMessageCount", history.size());
        body.put("store", "JsonFileChatMemoryStore");
        return body;
    }

    /** 查看某个 memoryId 的持久化历史。 */
    @GetMapping("/persistent/{memoryId}")
    public Map<String, Object> history(@PathVariable String memoryId) {
        List<ChatMessage> messages = persistentStore.getMessages(memoryId);
        return Map.of("memoryId", memoryId, "count", messages.size(),
                "messages", messages.stream().map(this::describe).toList());
    }

    /** 清空某个 memoryId 的持久化历史。 */
    @DeleteMapping("/persistent/{memoryId}")
    public Map<String, Object> clearPersistent(@PathVariable String memoryId) {
        persistentStore.deleteMessages(memoryId);
        windowMemories.remove(memoryId);
        return Map.of("memoryId", memoryId, "cleared", true);
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "Chat Memory",
                "docs", "https://docs.langchain4j.dev/tutorials/chat-memory",
                "endpoints", List.of("POST /api/chat-memory/message-window",
                        "POST /api/chat-memory/token-window",
                        "POST /api/chat-memory/persistent",
                        "GET /api/chat-memory/persistent/{memoryId}",
                        "DELETE /api/chat-memory/persistent/{memoryId}"),
                "persistedFiles", new ArrayList<>(persistentStore.persistedIds()));
    }

    private String textOf(ChatMessage message) {
        return message instanceof AiMessage ai ? ai.text() : String.valueOf(message);
    }

    private Map<String, Object> describe(ChatMessage message) {
        return Map.of("type", message.type().name(), "content", textOf(message));
    }

    public record MemoryChatRequest(String memoryId, String message, int maxMessages, int maxTokens) {

        public MemoryChatRequest {
            if (memoryId == null || memoryId.isBlank()) {
                memoryId = "default-session";
            }
            if (maxMessages <= 0) {
                maxMessages = 10;
            }
            if (maxTokens <= 0) {
                maxTokens = 500;
            }
        }
    }
}
