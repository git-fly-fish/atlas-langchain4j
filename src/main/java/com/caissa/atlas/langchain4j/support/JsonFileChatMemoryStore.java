package com.caissa.atlas.langchain4j.support;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 基于 JSON 文件的自定义 {@link ChatMemoryStore}（教程：chat-memory 的自定义持久化部分）。
 *
 * <p>默认的 {@code InMemoryChatMemoryStore} 进程退出即丢失；生产中通常落 MySQL / Redis。
 * 这里用「一个 memoryId 一个 json 文件」的最小实现演示 SPI 扩展方式，
 * 序列化交给官方的 {@link ChatMessageSerializer} / {@link ChatMessageDeserializer}，
 * 可完整保留多模态内容与 tool 消息。</p>
 */
public class JsonFileChatMemoryStore implements ChatMemoryStore {

    private static final Logger log = LoggerFactory.getLogger(JsonFileChatMemoryStore.class);

    private final Path baseDir;
    private final Map<Object, String> idToFileName = new ConcurrentHashMap<>();

    public JsonFileChatMemoryStore(Path baseDir) {
        this.baseDir = baseDir;
        try {
            Files.createDirectories(baseDir);
        } catch (IOException e) {
            throw new UncheckedIOException("无法创建记忆存储目录: " + baseDir, e);
        }
    }

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        Path file = fileOf(memoryId);
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            if (json.isBlank()) {
                return List.of();
            }
            return ChatMessageDeserializer.messagesFromJson(json);
        } catch (IOException e) {
            log.warn("读取记忆文件失败 {}: {}", file, e.toString());
            return List.of();
        }
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        Path file = fileOf(memoryId);
        try {
            Files.writeString(file, ChatMessageSerializer.messagesToJson(messages), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("写入记忆文件失败: " + file, e);
        }
    }

    @Override
    public void deleteMessages(Object memoryId) {
        try {
            Files.deleteIfExists(fileOf(memoryId));
        } catch (IOException e) {
            throw new UncheckedIOException("删除记忆文件失败: " + memoryId, e);
        }
    }

    /** 已持久化的 memoryId 列表，便于演示与排查。 */
    public List<String> persistedIds() {
        return idToFileName.values().stream().sorted().toList();
    }

    private Path fileOf(Object memoryId) {
        String fileName = idToFileName.computeIfAbsent(memoryId, id -> sanitize(String.valueOf(id)) + ".json");
        return baseDir.resolve(fileName);
    }

    private String sanitize(String raw) {
        return raw.replaceAll("[^a-zA-Z0-9-_]", "_");
    }
}
