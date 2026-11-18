package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * 教程章节 5：AI Services（本套教程的core章节）。
 *
 * <p>核心思想：把「拼消息 → 调模型 → 解析结果」的样板代码，替换为一个声明式接口。
 * 你只写接口签名 + 注解，LangChain4j 生成代理实现。</p>
 *
 * <p>本章覆盖：</p>
 * <ul>
 *   <li>基础调用与不同返回类型（String / AiMessage / ChatResponse / Result）</li>
 *   <li>{@code @V} 模板变量与 {@code fromResource} 外部提示词</li>
 *   <li>{@code @MemoryId} 多会话隔离</li>
 *   <li>{@code systemMessageProvider} 运行时动态系统提示</li>
 *   <li>{@code chatRequestTransformer} 请求级改写</li>
 *   <li>异步返回 {@link CompletableFuture}</li>
 * </ul>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/ai-services</p>
 */
@RestController
@RequestMapping("/api/ai-services")
public class Chapter05AiServicesController {

    private final ChatModel chatModel;

    /** 基础助手：所有能力都用注解声明。 */
    public interface BasicAssistant {

        String chat(@UserMessage String message);

        /** 返回类型可以是 LangChain4j 原生类型，便于拿到元数据。 */
        AiMessage chatAsAiMessage(@UserMessage String message);

        ChatResponse chatAsResponse(@UserMessage String message);

        /** Result 会带上 tokenUsage / sources / 原始请求等附加信息。 */
        Result<String> chatAsResult(@UserMessage String message);

        /** 异步：调用线程不阻塞。 */
        CompletableFuture<String> chatAsync(@UserMessage String message);
    }

    /** 模板变量 + 外部提示词文件。 */
    public interface TemplatedAssistant {

        @SystemMessage("你是一名 {{role}}，请用{{language}}回答，控制在 120 字以内。")
        String chatAsRole(@V("role") String role, @V("language") String language, @UserMessage String message);

        @SystemMessage(fromResource = "prompts/system-zh.txt")
        String chatWithExternalPrompt(@UserMessage String message);
    }

    /** 多会话隔离：同一个接口，不同 memoryId 各自独立历史。 */
    public interface MemoryAssistant {

        @SystemMessage("你是一个记账助手，记住用户说过的数字。")
        String chat(@MemoryId String memoryId, @UserMessage String message);
    }

    /** 运行时动态系统提示：systemMessageProvider 可以按使用者身份注入不同设定。 */
    public interface DynamicSystemAssistant {

        String chat(@UserMessage String message);
    }

    private final BasicAssistant basicAssistant;
    private final TemplatedAssistant templatedAssistant;
    private final MemoryAssistant memoryAssistant;
    private final Map<String, DynamicSystemAssistant> dynamicAssistants = new java.util.concurrent.ConcurrentHashMap<>();

    public Chapter05AiServicesController(ChatModel chatModel) {
        this.chatModel = chatModel;

        this.basicAssistant = AiServices.create(BasicAssistant.class, chatModel);
        this.templatedAssistant = AiServices.create(TemplatedAssistant.class, chatModel);

        this.memoryAssistant = AiServices.builder(MemoryAssistant.class)
                .chatModel(chatModel)
                .chatMemoryProvider(memoryId -> MessageWindowChatMemory.withMaxMessages(20))
                .build();
    }

    @PostMapping("/basic")
    public Map<String, Object> basic(@RequestBody PromptRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", basicAssistant.chat(request.prompt()));
        body.put("aiMessageText", basicAssistant.chatAsAiMessage(request.prompt()).text());
        ChatResponse response = basicAssistant.chatAsResponse(request.prompt());
        body.put("finishReason", String.valueOf(response.metadata().finishReason()));
        body.put("tokenUsage", response.metadata().tokenUsage());
        Result<String> result = basicAssistant.chatAsResult(request.prompt());
        body.put("resultContent", result.content());
        body.put("resultTokenUsage", result.tokenUsage());
        return body;
    }

    @PostMapping("/async")
    public Map<String, Object> async(@RequestBody PromptRequest request)
            throws ExecutionException, InterruptedException, java.util.concurrent.TimeoutException {
        CompletableFuture<String> future = basicAssistant.chatAsync(request.prompt());
        String answer = future.get(90, TimeUnit.SECONDS);
        return Map.of("answer", answer, "done", future.isDone());
    }

    @PostMapping("/role")
    public Map<String, Object> role(@RequestBody RoleRequest request) {
        String answer = templatedAssistant.chatAsRole(
                request.role() == null ? "资深 Java 架构师" : request.role(),
                request.language() == null ? "简体中文" : request.language(),
                request.prompt());
        return Map.of("answer", answer);
    }

    @PostMapping("/external-prompt")
    public Map<String, Object> externalPrompt(@RequestBody PromptRequest request) {
        return Map.of("answer", templatedAssistant.chatWithExternalPrompt(request.prompt()),
                "promptSource", "classpath:prompts/system-zh.txt");
    }

    @PostMapping("/memory")
    public Map<String, Object> memory(@RequestBody MemoryRequest request) {
        String answer = memoryAssistant.chat(request.memoryId(), request.message());
        return Map.of("memoryId", request.memoryId(), "answer", answer);
    }

    /** systemMessageProvider：同一个接口，不同使用者拿到不同人设。 */
    @PostMapping("/dynamic-system")
    public Map<String, Object> dynamicSystem(@RequestBody DynamicSystemRequest request) {
        String user = request.user() == null ? "guest" : request.user();
        DynamicSystemAssistant assistant = dynamicAssistants.computeIfAbsent(user, key ->
                AiServices.builder(DynamicSystemAssistant.class)
                        .chatModel(chatModel)
                        .systemMessageProvider(memoryId -> "assistant".equals(key)
                                ? "你是严谨的技术助手，回答必须给出依据。"
                                : "你是亲和的产品助手，回答口语化、简短。")
                        .build());
        return Map.of("user", user, "answer", assistant.chat(request.message()));
    }

    /**
     * chatRequestTransformer：在每次真正发起请求前改写 ChatRequest。
     * 典型用途：统一追加最大输出 token、切换模型、强制 JSON 输出等。
     */
    @PostMapping("/transformer")
    public Map<String, Object> transformer(@RequestBody PromptRequest request) {
        DynamicSystemAssistant assistant = AiServices.builder(DynamicSystemAssistant.class)
                .chatModel(chatModel)
                .chatRequestTransformer((ChatRequest chatRequest) -> chatRequest.toBuilder()
                        .parameters(chatRequest.parameters().overrideWith(
                                dev.langchain4j.model.chat.request.ChatRequestParameters.builder()
                                        .maxOutputTokens(120)
                                        .build()))
                        .build())
                .build();
        return Map.of("answer", assistant.chat(request.prompt()), "appliedMaxOutputTokens", 120);
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "AI Services",
                "docs", "https://docs.langchain4j.dev/tutorials/ai-services",
                "endpoints", List.of("POST /api/ai-services/basic",
                        "POST /api/ai-services/async",
                        "POST /api/ai-services/role",
                        "POST /api/ai-services/external-prompt",
                        "POST /api/ai-services/memory",
                        "POST /api/ai-services/dynamic-system",
                        "POST /api/ai-services/transformer"));
    }

    public record PromptRequest(String prompt) {
    }

    public record RoleRequest(String role, String language, String prompt) {
    }

    public record MemoryRequest(String memoryId, String message) {
    }

    public record DynamicSystemRequest(String user, String message) {
    }
}
