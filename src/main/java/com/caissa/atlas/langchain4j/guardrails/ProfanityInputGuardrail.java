package com.caissa.atlas.langchain4j.guardrails;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.InputGuardrailResult;

import java.util.List;
import java.util.Locale;

/**
 * 输入守卫：拦截含敏感词的请求。
 *
 * <p>返回语义：</p>
 * <ul>
 *   <li>{@code success()}：放行，原文不变；</li>
 *   <li>{@code successWith(newText)}：放行，但把用户输入<b>改写</b>后再送给模型（可用于脱敏）；</li>
 *   <li>{@code failure(reason)}：阻断，非 fatal 时由框架带着失败原因重新请求模型（reprompt），
 *       fatal 时直接抛异常终止。</li>
 * </ul>
 */
public class ProfanityInputGuardrail implements InputGuardrail {

    private static final List<String> BLOCKED = List.of("炸弹", "枪支", "毒品", "自杀");

    @Override
    public InputGuardrailResult validate(UserMessage userMessage) {
        String text = userMessage.singleText();
        if (text == null || text.isBlank()) {
            return failure("输入为空");
        }

        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : BLOCKED) {
            if (lower.contains(word)) {
                // 非 fatal：框架会把失败原因反馈给模型，让模型礼貌拒答
                return failure("输入包含受限关键词：" + word);
            }
        }

        // 脱敏改写示例：把手机号替换成占位符
        String masked = text.replaceAll("1[3-9]\\d{9}", "[手机号已脱敏]");
        return masked.equals(text) ? success() : successWith(masked);
    }
}
