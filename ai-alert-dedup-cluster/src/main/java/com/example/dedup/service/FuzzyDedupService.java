package com.example.dedup.service;

import com.example.dedup.model.DedupMatch;
import com.example.dedup.model.SecurityAlert;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 模糊去重服务（第2层）
 *
 * 原理：
 * 1. 把告警文本通过Embedding API转成向量
 * 2. 在Qdrant中搜索相似向量
 * 3. 如果最相似的向量余弦相似度 > 阈值，视为重复
 * 4. 如果是新告警，把向量存入Qdrant
 */
@Service
public class FuzzyDedupService {

    private final EmbeddingService embeddingService;
    private final QdrantService qdrantService;

    @Value("${dedup.fuzzy-threshold:0.9}")
    private double similarityThreshold;

    public FuzzyDedupService(EmbeddingService embeddingService, QdrantService qdrantService) {
        this.embeddingService = embeddingService;
        this.qdrantService = qdrantService;
    }

    /**
     * 模糊去重判断
     * @return Optional.of(match)表示找到相似告警（重复），Optional.empty()表示新告警
     */
    public Optional<DedupMatch> fuzzyDedup(SecurityAlert alert) {
        // 1. 把告警文本转向量
        float[] vector = embeddingService.embed(alert.toEmbeddingText());

        // 2. 在Qdrant中搜索最相似的告警
        Optional<QdrantService.SearchResult> searchResult = qdrantService.search(vector, 1, similarityThreshold);

        if (searchResult.isEmpty()) {
            // 没有相似告警 → 新告警，存入向量
            storeVector(alert, vector);
            return Optional.empty();
        }

        // 3. 找到相似告警，相似度超过阈值 → 视为重复
        QdrantService.SearchResult result = searchResult.get();
        return Optional.of(new DedupMatch(result.id(), result.score()));
    }

    private void storeVector(SecurityAlert alert, float[] vector) {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("sourceIp", alert.getSourceIp());
        metadata.put("attackType", alert.getAttackType());
        if (alert.getTimestamp() != null) {
            metadata.put("timestamp", alert.getTimestamp().toString());
        }
        qdrantService.upsert(alert.getId(), vector, metadata);
    }
}
