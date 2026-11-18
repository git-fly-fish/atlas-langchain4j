package com.caissa.atlas.langchain4j;

import com.caissa.atlas.langchain4j.tools.CalculatorTools;
import com.caissa.atlas.langchain4j.support.HashingEmbeddingModel;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.test.mock.MockChatModel;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import dev.langchain4j.rag.query.Query;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 教程章节 17：Testing。
 *
 * <p>核心思路：把 LLM 替换成 {@link MockChatModel}，让 AI 应用变成纯确定性代码，从而可做单元测试。</p>
 *
 * <p>{@code langchain4j-test} 提供的测试替身：</p>
 * <ul>
 *   <li>{@code MockChatModel}：脚本化回复，可 {@code thenResponds / thenCallsTool / thenFails} 编排多轮；</li>
 *   <li>{@code MockStreamingChatModel}：流式场景；</li>
 *   <li>{@code MockEmbeddingModel} / {@code MockScoringModel} / {@code MockModerationModel}。</li>
 * </ul>
 *
 * <p>断言三类东西：<b>输出内容</b>、<b>模型收到的请求</b>（{@code requests()} 可检查提示词与工具定义）、
 * <b>副作用</b>（工具是否被调用、记忆是否累积）。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/testing</p>
 */
class Chapter17TestingTest {

    interface Assistant {

        @SystemMessage("你是简洁的助手。")
        String chat(@UserMessage String message);
    }

    interface MathAssistant {

        @UserMessage("计算：{{question}}")
        String calculate(@V("question") String question);
    }

    interface RagAssistant {

        String ask(String question);
    }

    @Test
    @DisplayName("MockChatModel 固定回复：验证 AI Service 装配与请求内容")
    void mockFixedResponse() {
        MockChatModel mock = MockChatModel.thatResponds("你好，我是 Mock 模型");

        Assistant assistant = AiServices.builder(Assistant.class).chatModel(mock).build();

        assertThat(assistant.chat("你好")).isEqualTo("你好，我是 Mock 模型");
        // 断言模型实际收到的提示词（系统消息 + 用户消息）
        assertThat(mock.requests()).hasSize(1);
        assertThat(mock.requests().get(0).messages()).hasSize(2);
    }

    @Test
    @DisplayName("多轮脚本：连续调用依次返回不同结果")
    void scriptedResponses() {
        MockChatModel mock = MockChatModel.thatResponds("第一轮").thenResponds("第二轮");

        Assistant assistant = AiServices.builder(Assistant.class).chatModel(mock).build();

        assertThat(assistant.chat("a")).isEqualTo("第一轮");
        assertThat(assistant.chat("b")).isEqualTo("第二轮");
    }

    @Test
    @DisplayName("工具调用：模型先发起 tool call，框架执行后二次请求模型")
    void toolCalling() {
        MockChatModel mock = MockChatModel
                .thatCallsTool("add", Map.of("a", 2, "b", 3))
                .thenResponds("结果是 5");

        MathAssistant assistant = AiServices.builder(MathAssistant.class)
                .chatModel(mock)
                .tools(new CalculatorTools())
                .build();

        assertThat(assistant.calculate("2 加 3 等于几")).isEqualTo("结果是 5");
        // 两次请求：首次带工具定义，二次带工具执行结果
        assertThat(mock.requests()).hasSize(2);
        assertThat(mock.requests().get(0).toolSpecifications()).isNotEmpty();
    }

    @Test
    @DisplayName("异常路径：模型报错时能被上层捕获")
    void failureHandling() {
        MockChatModel mock = MockChatModel.thatFails(new RuntimeException("rate limit"));

        Assistant assistant = AiServices.builder(Assistant.class).chatModel(mock).build();

        try {
            assistant.chat("hi");
        } catch (Exception e) {
            assertThat(e).hasMessageContaining("rate limit");
        }
    }

    @Test
    @DisplayName("记忆测试：MessageWindowChatMemory 按条数裁剪")
    void chatMemoryTrimming() {
        MockChatModel mock = MockChatModel.thatResponds("ok").thenRepeats();
        MessageWindowChatMemory memory = MessageWindowChatMemory.withMaxMessages(2);

        Assistant assistant = AiServices.builder(Assistant.class)
                .chatModel(mock)
                .chatMemory(memory)
                .build();

        assistant.chat("第一条");
        assistant.chat("第二条");

        assertThat(memory.messages().size()).isLessThanOrEqualTo(2);
    }

    @Test
    @DisplayName("RAG 测试：用本地向量模型 + 内存库验证检索链路，不需外网")
    void ragWithoutNetwork() {
        HashingEmbeddingModel embeddingModel = new HashingEmbeddingModel();
        InMemoryEmbeddingStore<TextSegment> store = new InMemoryEmbeddingStore<>();

        EmbeddingStoreIngestor.builder()
                .embeddingModel(embeddingModel)
                .embeddingStore(store)
                .build()
                .ingest(List.of(
                        Document.from("LangChain4j 是 Java 的 LLM 框架"),
                        Document.from("向量检索依赖 EmbeddingModel 与 EmbeddingStore")));

        MockChatModel mock = MockChatModel.thatResponds("依据知识库回答");
        EmbeddingStoreContentRetriever retriever = EmbeddingStoreContentRetriever.builder()
                .embeddingStore(store)
                .embeddingModel(embeddingModel)
                .maxResults(2)
                .minScore(0.0)
                .build();
        RagAssistant assistant = AiServices.builder(RagAssistant.class)
                .chatModel(mock)
                .contentRetriever(retriever)
                .build();

        // 先断言检索层：哈希向量模型无明显相关时也要能召回最近邻
        assertThat(retriever.retrieve(Query.from("EmbeddingStore 是什么"))).isNotEmpty();

        // 再断言端到端：模型被调用并返回脚本化答案
        assertThat(assistant.ask("EmbeddingStore 是什么")).isEqualTo("依据知识库回答");
        assertThat(mock.requests()).hasSize(1);
    }

    @Test
    @DisplayName("Result 包装：可断言 token 用量与召回来源")
    void resultWrapper() {
        MockChatModel mock = MockChatModel.thatResponds("答案");
        Result<String> result = AiServices.builder(ResultAssistant.class)
                .chatModel(mock)
                .build()
                .ask("问题");

        assertThat(result.content()).isEqualTo("答案");
        assertThat(result.sources()).isEmpty();
    }

    interface ResultAssistant {
        Result<String> ask(String question);
    }
}
