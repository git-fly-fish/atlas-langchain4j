package com.caissa.atlas.langchain4j.support;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.TokenCountEstimator;

/**
 * 粗略 token 估算器。
 *
 * <p>LangChain4j 官方提供了各模型精确的 tokenizer（例如 OpenAI 的 jtokkit 实现）。
 * 为了不引入额外依赖，这里用「中英混排按字符数 / 2 向上取整」的经验近似，
 * 足够驱动 {@code TokenWindowChatMemory} 的裁剪逻辑演示。
 * 生产环境应替换为与目标模型匹配的精确 tokenizer。</p>
 */
public class SimpleTokenCountEstimator implements TokenCountEstimator {

    private static final int MESSAGE_OVERHEAD = 4;

    @Override
    public int estimateTokenCountInText(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return (int) Math.ceil(text.length() / 2.0d);
    }

    @Override
    public int estimateTokenCountInMessage(ChatMessage message) {
        return MESSAGE_OVERHEAD + estimateTokenCountInText(String.valueOf(message));
    }

    @Override
    public int estimateTokenCountInMessages(Iterable<ChatMessage> messages) {
        int total = 0;
        for (ChatMessage message : messages) {
            total += estimateTokenCountInMessage(message);
        }
        return total;
    }
}
