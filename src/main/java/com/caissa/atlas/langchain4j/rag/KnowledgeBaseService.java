package com.caissa.atlas.langchain4j.rag;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 10 的 RAG 支撑：向量库 + 摄入流水线。
 *
 * <p>完整 RAG 链路（教程划分）：</p>
 * <pre>
 * ① 加载 Document → ② 切分 TextSegment → ③ Embedding → ④ 存 EmbeddingStore
 *                                                        ↓
 * 用户提问 → ⑤ Embedding 查询 → ⑥ 相似度检索 → ⑦ 注入 Prompt → ⑧ 模型回答
 * </pre>
 *
 * <p>本类负责 ①~④ 与 ⑤~⑥；⑦~⑧ 由 {@code ContentRetriever} + AI Service 完成。</p>
 *
 * <p>存储选型：演示用 {@link InMemoryEmbeddingStore}，生产替换为 PgVector / Milvus / Redis 等，
 * 接口 {@link EmbeddingStore} 不变，代码零改动。</p>
 */
@Service
public class KnowledgeBaseService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseService.class);

    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore = new InMemoryEmbeddingStore<>();
    private final EmbeddingStoreIngestor ingestor;
    private final List<String> ingestedSources = new ArrayList<>();

    public KnowledgeBaseService(EmbeddingModel embeddingModel) {
        this.embeddingModel = embeddingModel;
        // 摄入流水线的可插拔点：DocumentTransformer（解析/清洗）、DocumentSplitter（切分）、
        // TextSegmentTransformer（元数据补全）、EmbeddingModel、EmbeddingStore
        this.ingestor = EmbeddingStoreIngestor.builder()
                .documentSplitter(DocumentSplitters.recursive(300, 50))
                .embeddingModel(embeddingModel)
                .embeddingStore(embeddingStore)
                .build();
    }

    /** 启动时灌入一批内置知识，保证接口开箱可问。 */
    @PostConstruct
    public void initDefaultDocs() {
        List<Document> docs = List.of(
                doc("LangChain4j 简介",
                        "LangChain4j 是 Java 生态的 LLM 应用开发框架，目标是提供统一 API 对接 15+ 家模型供应商"
                                + "（OpenAI、Anthropic、Google Gemini、Azure OpenAI、Ollama、通义千问、DeepSeek 等），"
                                + "并提供提示词模板、AI Services、工具调用、RAG、记忆、守卫等上层能力。"),
                doc("AI Services 是什么",
                        "AI Services 是 LangChain4j 的声明式编程模型：开发者只声明一个 Java 接口，方法上加 "
                                + "@SystemMessage、@UserMessage、@V、@MemoryId 等注解，LangChain4j 通过动态代理自动完成"
                                + "提示词拼装、模型调用、结果解析。方法返回值可以是 String、AiMessage、ChatResponse、"
                                + "POJO、List、Result、TokenStream 或 CompletableFuture。"),
                doc("Chat Memory 的两种窗口策略",
                        "MessageWindowChatMemory 按消息条数保留最近 N 条；TokenWindowChatMemory 按 token 预算裁剪，"
                                + "更贴合模型的上下文窗口限制。两者都通过 ChatMemoryStore 持久化，默认实现是内存版，"
                                + "可自行实现 ChatMemoryStore 接口落库，实现跨进程记忆。"),
                doc("RAG 的检索增强流程",
                        "RAG 先用 EmbeddingModel 把文档切分后的 TextSegment 向量化，存入 EmbeddingStore；"
                                + "用户提问时把问题向量化，做相似度检索取回 Top-K 片段，再拼进 Prompt 交给模型。"
                                + "LangChain4j 中由 EmbeddingStoreIngestor 完成摄入，EmbeddingStoreContentRetriever 完成检索，"
                                + "默认切分器为 DocumentSplitters.recursive(maxSegmentSize, overlap)。"),
                doc("Guardrails 的作用位置",
                        "InputGuardrail 在模型调用前校验或改写用户输入，OutputGuardrail 在返回前校验模型输出。"
                                + "failure() 默认非致命，会带着失败原因重新请求模型；successWith() 可静默改写内容；"
                                + "fatal 失败会直接终止调用。守卫是纯本地逻辑，不额外消耗 token。"),
                doc("Tools 与 Function Calling",
                        "在方法上加 @Tool 描述用途、参数上加 @P 描述语义，LangChain4j 会把它转换成 ToolSpecification，"
                                + "随请求一起发给模型。模型决定调用哪个工具、传什么参数，框架负责执行并把结果回灌给模型，"
                                + "循环直到模型给出最终答案。可通过 toolExecutionErrorHandler 处理执行异常，"
                                + "通过 hallucinatedToolNameStrategy 兜底模型编造的工具名。"));
        ingest(docs);
        log.info("RAG 内置知识库初始化完成，已摄入 {} 篇文档", docs.size());
    }

    /** 摄入原始文本，返回切分后的片段数等信息。 */
    public Map<String, Object> ingestText(String text, String source) {
        Metadata metadata = new Metadata();
        metadata.put("source", source == null ? "manual" : source);
        Document document = Document.from(text, metadata);
        var result = ingestor.ingest(document);
        ingestedSources.add(metadata.getString("source"));
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("source", metadata.getString("source"));
        info.put("characters", text.length());
        info.put("segments", result.tokenUsage() == null ? -1 : 0);
        info.put("storedSegments", embeddingStore.toString());
        info.put("totalSources", ingestedSources.size());
        return info;
    }

    /** 直接摄入 Document 列表（内部初始化用）。 */
    public void ingest(List<Document> documents) {
        ingestor.ingest(documents);
        documents.forEach(d -> ingestedSources.add(d.metadata().getString("source")));
    }

    /** 原始检索：返回命中片段、相似度分数与元数据，便于调参（maxResults / minScore）。 */
    public List<Map<String, Object>> search(String query, int maxResults, double minScore) {
        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(embeddingModel.embed(query).content())
                .maxResults(maxResults)
                .minScore(minScore)
                .build();
        return embeddingStore.search(request).matches().stream()
                .map(this::describe)
                .toList();
    }

    public EmbeddingStore<TextSegment> store() {
        return embeddingStore;
    }

    public EmbeddingModel embeddingModel() {
        return embeddingModel;
    }

    public List<String> sources() {
        return List.copyOf(ingestedSources);
    }

    private Map<String, Object> describe(EmbeddingMatch<TextSegment> match) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("score", Math.round(match.score() * 10000) / 10000.0);
        item.put("text", match.embedded().text());
        item.put("source", match.embedded().metadata().getString("source"));
        return item;
    }

    private Document doc(String source, String text) {
        Metadata metadata = new Metadata();
        metadata.put("source", source);
        return Document.from(text, metadata);
    }
}
