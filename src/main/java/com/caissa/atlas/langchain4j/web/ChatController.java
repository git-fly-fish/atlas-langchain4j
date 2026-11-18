package com.caissa.atlas.langchain4j.web;

import com.caissa.atlas.langchain4j.assistant.ChatAssistant;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 对话接口：把 HTTP 请求转交给声明式 {@link ChatAssistant}。
 */
@RestController
@RequestMapping("/api")
public class ChatController {

    private final ChatAssistant chatAssistant;

    public ChatController(ChatAssistant chatAssistant) {
        this.chatAssistant = chatAssistant;
    }

    @PostMapping("/chat")
    public ResponseEntity<?> chat(@RequestBody ChatRequest request) {
        if (request == null || request.message() == null || request.message().isBlank()) {
            return ResponseEntity.badRequest().body(new ChatResponse("message 不能为空"));
        }
        return ResponseEntity.ok(new ChatResponse(chatAssistant.chat(request.message())));
    }
}
