package com.caissa.atlas.langchain4j.web;

import com.caissa.atlas.langchain4j.rag.KnowledgeBaseService;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.rag.DefaultRetrievalAugmentor;
import dev.langchain4j.rag.content.aggregator.DefaultContentAggregator;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.rag.query.transformer.CompressingQueryTransformer;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 10：RAG（Retrieval-Augmented Generation）。
 *
 * <p>三个层次递进：</p>
 * <ol>
 *   <li>{@code /search}：只做向量检索，观察 score 与切分粒度，用于调参；</li>
 *   <li>{@code /ask}：{@code ContentRetriever} + AI Service，最常用的 RAG 形态；</li>
 *   <li>{@code /ask-with-sources}：返回 {@code Result}，拿到命中的原始片段做引用溯源；</li>
 *   <li>{@code /low-level}：{@code DefaultRetrievalAugmentor} 自定义流水线
 *       （QueryTransformer 改写查询 → ContentRetriever 检索 → ContentAggregator 聚合）。</li>
 * </ol>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/rag</p>
 */
@RestController
@RequestMapping("/api/rag")
public class Chapter10RagController {

    private final ChatModel chatModel;
    private final KnowledgeBaseService knowledgeBase;
    private final RagAssistant ragAssistant;
    private final RagAssistant augmentorAssistant;

    public Chapter10RagController(ChatModel chatModel, KnowledgeBaseService knowledgeBase) {
        this.chatModel = chatModel;
        this.knowledgeBase = knowledgeBase;

        EmbeddingStoreContentRetriever retriever = EmbeddingStoreContentRetriever.builder()
                .embeddingStore(knowledgeBase.store())
                .embeddingModel(knowledgeBase.embeddingModel())
                .maxResults(3)
                .minScore(0.5)
                .build();

        this.ragAssistant = AiServices.builder(RagAssistant.class)
                .chatModel(chatModel)
                .contentRetriever(retriever)
                .build();

        // 低层：显式装配 RetrievalAugmentor，可插入查询改写、多路检索、重排序、聚合
        this.augmentorAssistant = AiServices.builder(RagAssistant.class)
                .chatModel(chatModel)
                .retrievalAugmentor(DefaultRetrievalAugmentor.builder()
                        .queryTransformer(new CompressingQueryTransformer(chatModel))
                        .contentRetriever(retriever)
                        .contentAggregator(new DefaultContentAggregator())
                        .build())
                .build();
    }

    public interface RagAssistant {

        @SystemMessage("你是知识库问答助手。只依据检索到的内容回答；检索不到就说「知识库中没有相关信息」，不要编造。")
        String ask(@UserMessage String question);
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody AskRequest request) {
        return Map.of("answer", ragAssistant.ask(request.question()));
    }

    @PostMapping("/ask-with-sources")
    public Map<String, Object> askWithSources(@RequestBody AskRequest request) {
        Result<String> result = AiServices.builder(SourceAwareAssistant.class)
                .chatModel(chatModel)
                .contentRetriever(EmbeddingStoreContentRetriever.builder()
                        .embeddingStore(knowledgeBase.store())
                        .embeddingModel(knowledgeBase.embeddingModel())
                        .maxResults(3)
                        .minScore(0.5)
                        .build())
                .build()
                .ask(request.question());

        List<Map<String, Object>> sources = result.sources().stream()
                .map(content -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("text", content.textSegment().text());
                    item.put("source", content.textSegment().metadata().getString("source"));
                    return item;
                })
                .toList();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", result.content());
        body.put("tokenUsage", result.tokenUsage());
        body.put("sources", sources);
        return body;
    }

    public interface SourceAwareAssistant {

        @SystemMessage("你是知识库问答助手，依据检索内容作答，用简体中文。")
        Result<String> ask(@UserMessage String question);
    }

    @PostMapping("/low-level")
    public Map<String, Object> lowLevel(@RequestBody AskRequest request) {
        return Map.of("answer", augmentorAssistant.ask(request.question()),
                "pipeline", List.of("CompressingQueryTransformer", "EmbeddingStoreContentRetriever", "DefaultContentAggregator"));
    }

    /** 原始向量检索，方便观察切分粒度与相似度分布。 */
    @GetMapping("/search")
    public Map<String, Object> search(@RequestParam String q,
                                      @RequestParam(defaultValue = "3") int maxResults,
                                      @RequestParam(defaultValue = "0") double minScore) {
        return Map.of("query", q, "matches", knowledgeBase.search(q, maxResults, minScore));
    }

    @PostMapping("/ingest")
    public Map<String, Object> ingest(@RequestBody IngestRequest request) {
        return knowledgeBase.ingestText(request.text(), request.source());
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "RAG",
                "docs", "https://docs.langchain4j.dev/tutorials/rag",
                "store", "InMemoryEmbeddingStore",
                "embeddingModel", knowledgeBase.embeddingModel().getClass().getSimpleName(),
                "sources", knowledgeBase.sources(),
                "endpoints", List.of("POST /api/rag/ask",
                        "POST /api/rag/ask-with-sources",
                        "POST /api/rag/low-level",
                        "POST /api/rag/ingest",
                        "GET  /api/rag/search?q=..."));
    }

    public record AskRequest(String question) {
    }

    public record IngestRequest(String text, String source) {
    }
}
