package com.caissa.atlas.langchain4j.assistant;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.UserMessage;

/**
 * 带记忆隔离的声明式 AI Service。
 *
 * <p>{@link MemoryId} 决定了会话隔离的粒度：同一个 memoryId 复用同一份 ChatMemory，
 * 不同 memoryId 之间互不可见。这是多用户 / 多会话场景的核心机制。</p>
 */
public interface MemoryAssistant {

    String chat(@MemoryId String memoryId, @UserMessage String message);
}
