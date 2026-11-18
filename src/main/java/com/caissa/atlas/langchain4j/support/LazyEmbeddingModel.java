package com.caissa.atlas.langchain4j.support;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.allminilml6v2q.AllMiniLmL6V2QuantizedEmbeddingModel;
import dev.langchain4j.model.output.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 懒加载 + 自动降级的向量模型。
 *
 * <p>首次调用时尝试加载 ONNX 本地模型 {@link AllMiniLmL6V2QuantizedEmbeddingModel}（真实语义向量，384 维）；
 * 若权重下载失败（离线环境）或推理依赖缺失，则自动降级为 {@link HashingEmbeddingModel}，
 * 并打 WARN 日志说明原因。降级后系统仍可完整演示 RAG / 分类 / 向量库链路。</p>
 */
public class LazyEmbeddingModel implements EmbeddingModel {

    private static final Logger log = LoggerFactory.getLogger(LazyEmbeddingModel.class);

    private volatile EmbeddingModel delegate;

    @Override
    public Response<Embedding> embed(String text) {
        return delegate().embed(text);
    }

    @Override
    public Response<Embedding> embed(TextSegment textSegment) {
        return delegate().embed(textSegment);
    }

    @Override
    public Response<List<Embedding>> embedAll(List<TextSegment> textSegments) {
        return delegate().embedAll(textSegments);
    }

    @Override
    public int dimension() {
        return delegate().dimension();
    }

    /** 返回当前实际生效的实现名，便于接口自检展示。 */
    public String delegateName() {
        return delegate().getClass().getSimpleName();
    }

    private EmbeddingModel delegate() {
        EmbeddingModel local = this.delegate;
        if (local == null) {
            synchronized (this) {
                local = this.delegate;
                if (local == null) {
                    local = createDelegate();
                    this.delegate = local;
                }
            }
        }
        return local;
    }

    private EmbeddingModel createDelegate() {
        try {
            AllMiniLmL6V2QuantizedEmbeddingModel onnx = new AllMiniLmL6V2QuantizedEmbeddingModel();
            // 触发一次真实推理，确保权重可加载（失败会在此暴露）
            onnx.embed("warmup");
            log.info("向量模型已启用：AllMiniLmL6V2QuantizedEmbeddingModel（本地 ONNX，384 维）");
            return onnx;
        } catch (Throwable t) {
            log.warn("本地 ONNX 向量模型加载失败，降级为 HashingEmbeddingModel。原因: {}", t.toString());
            return new HashingEmbeddingModel();
        }
    }
}
