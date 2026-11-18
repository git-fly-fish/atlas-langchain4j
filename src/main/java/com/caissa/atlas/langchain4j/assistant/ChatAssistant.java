package com.caissa.atlas.langchain4j.assistant;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * 声明式 AI Service：只需定义接口，LangChain4j 通过 {@code AiServices.builder(...)} 生成代理实现。
 *
 * <p>人设由 {@link SystemMessage} 固化，调用方只需传入用户消息。</p>
 */
public interface ChatAssistant {

    @SystemMessage("""
            你是 Caissa Atlas 工程团队的技术助理。
            回答要求：中文、准确、简洁，先给结论再给要点；
            涉及代码时给出可运行的最小示例；不确定的内容必须明确说明，禁止编造。
            """)
    String chat(@UserMessage String message);
}
