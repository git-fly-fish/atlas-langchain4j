package com.caissa.atlas.langchain4j.guardrails;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;

import java.util.List;

/**
 * 输出守卫：合规检查 + 超长截断。
 *
 * <p>典型用途：</p>
 * <ul>
 *   <li>敏感内容过滤 → {@code failure(...)} 触发 reprompt；</li>
 *   <li>格式校验（必须以 JSON 开头、必须含某字段）→ failure；</li>
 *   <li>长度裁剪 → {@code successWith(截断后的文本)}，模型输出被替换后再返回给调用方。</li>
 * </ul>
 */
public class LengthAndPolicyOutputGuardrail implements OutputGuardrail {

    private static final List<String> FORBIDDEN = List.of("密码是", "身份证号是");
    private static final int MAX_LENGTH = 300;

    @Override
    public OutputGuardrailResult validate(AiMessage aiMessage) {
        String text = aiMessage.text();
        if (text == null || text.isBlank()) {
            return failure("模型返回空内容");
        }

        for (String word : FORBIDDEN) {
            if (text.contains(word)) {
                return failure("输出包含不允许披露的信息片段：" + word);
            }
        }

        if (text.length() > MAX_LENGTH) {
            String truncated = text.substring(0, MAX_LENGTH) + "…（已按输出守卫规则截断）";
            return successWith(AiMessage.from(truncated));
        }
        return success();
    }
}
