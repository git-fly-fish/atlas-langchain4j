package com.caissa.atlas.langchain4j.web;

import com.caissa.atlas.langchain4j.guardrails.LengthAndPolicyOutputGuardrail;
import com.caissa.atlas.langchain4j.guardrails.ProfanityInputGuardrail;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 8：Guardrails（输入/输出守卫）。
 *
 * <p>执行顺序：</p>
 * <pre>
 * 用户输入 → [InputGuardrail 链] → 模型调用 → [OutputGuardrail 链] → 返回
 * </pre>
 *
 * <p>要点：</p>
 * <ul>
 *   <li>守卫在模型调用<b>之前/之后</b>同步执行，不消耗额外 token；</li>
 *   <li>{@code failure()} 默认非致命，会带上失败原因重新请求模型（相当于自动重试 + 纠正）；</li>
 *   <li>{@code successWith(...)} 可静默改写输入或输出，调用方无感；</li>
 *   <li>多个守卫按注册顺序串行执行，任一 fatal 失败即终止。</li>
 * </ul>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/guardrails</p>
 */
@RestController
@RequestMapping("/api/guardrails")
public class Chapter08GuardrailsController {

    private final GuardedAssistant guardedAssistant;

    public Chapter08GuardrailsController(ChatModel chatModel) {
        this.guardedAssistant = AiServices.builder(GuardedAssistant.class)
                .chatModel(chatModel)
                .inputGuardrails(new ProfanityInputGuardrail())
                .outputGuardrails(new LengthAndPolicyOutputGuardrail())
                .build();
    }

    public interface GuardedAssistant {

        @SystemMessage("你是企业客服助手，用简体中文回答，不得输出现金密码、身份证号等敏感信息。")
        String chat(@UserMessage String message);
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody PromptRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        try {
            body.put("answer", guardedAssistant.chat(request.prompt()));
            body.put("blocked", false);
        } catch (Exception e) {
            body.put("answer", null);
            body.put("blocked", true);
            body.put("error", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        body.put("inputGuardrails", List.of("ProfanityInputGuardrail"));
        body.put("outputGuardrails", List.of("LengthAndPolicyOutputGuardrail"));
        return body;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "Guardrails",
                "docs", "https://docs.langchain4j.dev/tutorials/guardrails",
                "endpoint", "POST /api/guardrails/chat",
                "rules", List.of("输入含受限词 → failure 触发 reprompt 礼貌拒答",
                        "输入含手机号 → successWith 脱敏后送模型",
                        "输出超 300 字 → successWith 截断",
                        "输出含敏感片段 → failure 触发重生成"));
    }

    public record PromptRequest(String prompt) {
    }
}
