package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageJsonCodec;
import dev.langchain4j.data.message.JacksonChatMessageJsonCodec;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 21：Logging 与 JSON Codec。
 *
 * <p><b>Logging 三档</b>（在 OpenAiChatModel builder 上开）：</p>
 * <ul>
 *   <li>{@code logRequests(true)}：打印完整请求体（含提示词、工具定义）；</li>
 *   <li>{@code logResponses(true)}：打印完整响应体；</li>
 *   <li>{@code logRequests(true).logResponses(true)}：联调排障时最有用，生产慎用（含用户隐私）。</li>
 * </ul>
 * <p>结构化观测请用 {@code ChatModelListener}（见第 12 章），日志只用于本地排障。</p>
 *
 * <p><b>JSON Codec</b> 负责 ChatMessage ↔ JSON 的序列化，用于持久化对话、跨进程传递、
 * 以及自定义消息类型的扩展。默认走 Jackson，可自行实现
 * {@link ChatMessageJsonCodec} 替换（如改用 Gson 或加字段脱敏）。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/logging 、
 * https://docs.langchain4j.dev/tutorials/json</p>
 */
@RestController
@RequestMapping("/api/logging-json")
public class Chapter21LoggingJsonController {

    private static final Logger log = LoggerFactory.getLogger(Chapter21LoggingJsonController.class);

    private final ChatModel chatModel;

    public Chapter21LoggingJsonController(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    /** 日志开关说明 + 运行期打一条样例日志（脱敏后才可上线）。 */
    @GetMapping("/logging-info")
    public Map<String, Object> loggingInfo() {
        log.info("[logging-demo] 这是一条业务日志，模型请求/响应日志由 logRequests/logResponses 控制");
        return Map.of(
                "logging", List.of(
                        "OpenAiChatModel.builder().logRequests(true)   // 打印请求",
                        "OpenAiChatModel.builder().logResponses(true)  // 打印响应",
                        "application.yml: logging.level.dev.langchain4j=DEBUG  // 也可从日志级别打开"),
                "warning", "生产环境不要全量打印请求/响应，用户提示词可能含敏感信息",
                "structuredAlternative", "ChatModelListener → 指标/链路追踪（第 12 章 Observability）",
                "jsonCodec", "ChatMessageJsonCodec 默认 JacksonChatMessageJsonCodec，可替换实现");
    }

    /** 演示 JSON Codec：消息 ↔ JSON 往返序列化。 */
    @PostMapping("/json-roundtrip")
    public Map<String, Object> jsonRoundTrip(@RequestBody(required = false) PromptRequest request) {
        String prompt = request == null || request.prompt() == null ? "你好，介绍一下你自己" : request.prompt();

        ChatMessageJsonCodec codec = new JacksonChatMessageJsonCodec();
        List<ChatMessage> messages = List.of(
                SystemMessage.from("你是简洁的助手"),
                UserMessage.from(prompt),
                AiMessage.from("（示例回复，用于演示编解码）"));

        String json = codec.messagesToJson(messages);
        List<ChatMessage> decoded = codec.messagesFromJson(json);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("codec", codec.getClass().getSimpleName());
        body.put("json", json);
        body.put("roundTripCount", decoded.size());
        body.put("roundTripTypes", decoded.stream().map(m -> m.getClass().getSimpleName()).toList());
        body.put("singleMessageJson", codec.messageToJson(messages.get(1)));
        return body;
    }

    /** 对比：同一提示词开启/关闭日志的实际影响，便于理解开销。 */
    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody PromptRequest request) {
        long start = System.currentTimeMillis();
        String answer = chatModel.chat(request.prompt());
        long cost = System.currentTimeMillis() - start;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", answer);
        body.put("elapsedMs", cost);
        return body;
    }

    public record PromptRequest(String prompt) {
    }
}
