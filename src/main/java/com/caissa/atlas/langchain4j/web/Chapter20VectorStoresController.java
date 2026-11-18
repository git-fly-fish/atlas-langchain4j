package com.caissa.atlas.langchain4j.web;

import com.caissa.atlas.langchain4j.support.HashingEmbeddingModel;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.filter.Filter;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;

/**
 * 教程章节 20：Embedding (Vector) Stores。
 *
 * <p>{@code EmbeddingStore} 负责「向量写进去 / 相似度搜出来」，是 RAG 的存储层。
 * LangChain4j 对上提供统一接口，底层可换 InMemory、Redis、PGVector、Milvus、Elasticsearch 等：</p>
 *
 * <pre>
 * List&lt;Embedding&gt; embedAll(...)              写入前置：EmbeddingModel 把文本转向量
 * store.add(embedding)                      单条写入
 * store.addAll(embeddings, segments)        批量写入（带原文）
 * store.search(EmbeddingSearchRequest)      相似度检索（可带 Filter / minScore / maxResults）
 * store.removeAll(filter)                   按元数据删除（多租户隔离常用）
 * </pre>
 *
 * <p>本示例用 {@link InMemoryEmbeddingStore}（进程内、重启即失效），
 * 真实项目把同一段代码里的 store 换成 RedisEmbeddingStore 等即可，业务代码不动。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/embedding-stores</p>
 */
@RestController
@RequestMapping("/api/vector-stores")
public class Chapter20VectorStoresController {

    private final InMemoryEmbeddingStore<TextSegment> store = new InMemoryEmbeddingStore<>();
    private final EmbeddingModel embeddingModel;
    private final List<String> storeCandidates = List.of(
            "InMemoryEmbeddingStore（演示/测试）",
            "RedisEmbeddingStore（需 langchain4j-community-redis + Redis Stack）",
            "PgVectorEmbeddingStore（需 langchain4j-pgvector + PostgreSQL + pgvector 扩展）",
            "MilvusEmbeddingStore、ElasticsearchEmbeddingStore、Neo4jEmbeddingStore、Qdrant、Weaviate（各自独立 artifact）");

    public Chapter20VectorStoresController(ObjectProvider<EmbeddingModel> embeddingModelProvider) {
        // 优先用配置里的真实 embedding 模型；离线时退回本地哈希模型
        EmbeddingModel bean = embeddingModelProvider.getIfAvailable();
        this.embeddingModel = bean != null ? bean : new HashingEmbeddingModel();
    }

    /** 写入：区分租户与文档类型，便于后续按元数据过滤。 */
    @PostMapping("/ingest")
    public Map<String, Object> ingest(@RequestBody(required = false) IngestRequest request) {
        String tenant = request == null || request.tenant() == null ? "tenant-a" : request.tenant();
        List<TextSegment> segments = List.of(
                TextSegment.from("网关限流默认每秒 1000 请求，超出返回 429",
                        Metadata.from(Map.of("tenant", tenant, "type", "gateway", "docId", "g1"))),
                TextSegment.from("订单服务超时重试 3 次，采用指数退避",
                        Metadata.from(Map.of("tenant", tenant, "type", "order", "docId", "o1"))),
                TextSegment.from("风控规则：单笔超过 5000 元的退款需二级审批",
                        Metadata.from(Map.of("tenant", tenant, "type", "risk", "docId", "r1")))
        );

        List<Embedding> embeddings = embeddingModel.embedAll(segments).content();
        store.addAll(embeddings, segments);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenant", tenant);
        body.put("ingested", segments.size());
        body.put("embeddingModel", embeddingModel.getClass().getSimpleName());
        return body;
    }

    /** 检索：向量相似度 + 元数据过滤 + 分数阈值。 */
    @PostMapping("/search")
    public Map<String, Object> search(@RequestBody SearchRequest request) {
        Embedding queryEmbedding = embeddingModel.embed(request.query()).content();

        Filter filter = null;
        if (request.type() != null && !request.type().isBlank()) {
            filter = metadataKey("type").isEqualTo(request.type());
        }

        EmbeddingSearchRequest searchRequest = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .filter(filter)
                .maxResults(request.maxResults() == null ? 3 : request.maxResults())
                .minScore(0.0)
                .build();

        EmbeddingSearchResult<TextSegment> result = store.search(searchRequest);
        List<Map<String, Object>> matches = result.matches().stream()
                .map((EmbeddingMatch<TextSegment> m) -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("score", Math.round(m.score() * 10000d) / 10000d);
                    item.put("text", m.embedded().text());
                    item.put("metadata", m.embedded().metadata().toMap());
                    return item;
                })
                .toList();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", request.query());
        body.put("filter", request.type() == null ? "none" : "type == " + request.type());
        body.put("matches", matches);
        return body;
    }

    /** 按元数据删除（多租户数据清理场景）。 */
    @PostMapping("/delete-by-tenant")
    public Map<String, Object> deleteByTenant(@RequestBody DeleteRequest request) {
        int before = store.search(EmbeddingSearchRequest.builder()
                .queryEmbedding(embeddingModel.embed("查询").content())
                .maxResults(100)
                .minScore(0.0)
                .build()).matches().size();

        store.removeAll(metadataKey("tenant").isEqualTo(request.tenant()));

        int after = store.search(EmbeddingSearchRequest.builder()
                .queryEmbedding(embeddingModel.embed("查询").content())
                .maxResults(100)
                .minScore(0.0)
                .build()).matches().size();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenant", request.tenant());
        body.put("removed", Math.max(0, before - after));
        body.put("remaining", after);
        return body;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "Embedding (Vector) Stores",
                "docs", "https://docs.langchain4j.dev/tutorials/embedding-stores",
                "activeStore", "InMemoryEmbeddingStore",
                "embeddingModel", embeddingModel.getClass().getSimpleName(),
                "candidates", storeCandidates,
                "endpoints", List.of("POST /api/vector-stores/ingest", "POST /api/vector-stores/search",
                        "POST /api/vector-stores/delete-by-tenant"));
    }

    public record IngestRequest(String tenant) {
    }

    public record SearchRequest(String query, String type, Integer maxResults) {
    }

    public record DeleteRequest(String tenant) {
    }
}
