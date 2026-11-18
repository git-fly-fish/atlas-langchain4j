package com.caissa.atlas.langchain4j.support;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 纯本地、零依赖的哈希向量模型（确定性）。
 *
 * <p><b>定位</b>：仅作为「离线兜底」。ONNX 本地模型（AllMiniLmL6V2QuantizedEmbeddingModel）
 * 首次加载需要联网下载权重，在无外网环境下会失败；此时退回本实现，
 * 保证 RAG / 分类 / 向量库等章节的<b>代码链路</b>可以完整跑通。</p>
 *
 * <p><b>局限</b>：基于字符 n-gram 哈希 + L2 归一化，只捕捉字面相似度，
 * 无语义理解能力。真实场景请使用 ONNX 本地模型或云端 embedding 接口。</p>
 */
public class HashingEmbeddingModel implements EmbeddingModel {

    private static final int DIMENSION = 384;

    @Override
    public Response<Embedding> embed(String text) {
        return Response.from(Embedding.from(vectorize(text)));
    }

    @Override
    public Response<Embedding> embed(TextSegment textSegment) {
        return embed(textSegment == null ? "" : textSegment.text());
    }

    @Override
    public Response<List<Embedding>> embedAll(List<TextSegment> textSegments) {
        List<Embedding> result = new ArrayList<>(textSegments.size());
        for (TextSegment segment : textSegments) {
            result.add(embed(segment).content());
        }
        return Response.from(result);
    }

    @Override
    public int dimension() {
        return DIMENSION;
    }

    private float[] vectorize(String text) {
        float[] vector = new float[DIMENSION];
        String normalized = text == null ? "" : text.toLowerCase(Locale.ROOT);
        int length = normalized.length();
        for (int i = 0; i < length; i++) {
            for (int n = 1; n <= 3 && i + n <= length; n++) {
                String gram = normalized.substring(i, i + n);
                vector[Math.floorMod(gram.hashCode(), DIMENSION)] += 1.0f / n;
            }
        }
        double norm = 0.0d;
        for (float v : vector) {
            norm += v * v;
        }
        if (norm > 0) {
            float factor = (float) (1.0d / Math.sqrt(norm));
            for (int i = 0; i < vector.length; i++) {
                vector[i] = vector[i] * factor;
            }
        }
        return vector;
    }
}
