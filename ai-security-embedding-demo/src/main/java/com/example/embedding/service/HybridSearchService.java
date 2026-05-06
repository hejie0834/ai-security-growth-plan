package com.example.embedding.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 混合检索服务（向量检索 + 关键词检索）
 *
 * 学习要点：
 * 1. 混合检索 = 向量检索（语义） + 关键词检索（精确）
 * 2. 使用RRF（Reciprocal Rank Fusion）算法合并结果
 * 3. 优点：既保证语义相关，又保证关键词精确
 *
 * 混合检索流程：
 * 用户查询 → 向量检索Top20 + 关键词检索Top20 → RRF合并 → 重排序 → 取Top5
 */
@Service
public class HybridSearchService {

    private static final Logger log = LoggerFactory.getLogger(HybridSearchService.class);

    private final EmbeddingService embeddingService;
    private final QdrantService qdrantService;
    private final BM25Service bm25Service;

    // RRF参数（k值，通常取60）
    private static final int RRF_K = 60;

    public HybridSearchService(EmbeddingService embeddingService,
                                QdrantService qdrantService,
                                BM25Service bm25Service) {
        this.embeddingService = embeddingService;
        this.qdrantService = qdrantService;
        this.bm25Service = bm25Service;
    }

    /**
     * 混合检索结果
     */
    public record HybridResult(String id, double score, String content, String source,
                               double vectorScore, double bm25Score) {}

    /**
     * 混合检索
     *
     * @param query 查询文本
     * @param limit 返回Top几条
     * @param vectorWeight 向量检索权重（0-1，默认0.6）
     * @param bm25Weight 关键词检索权重（0-1，默认0.4）
     * @return 混合检索结果
     */
    public List<HybridResult> search(String query, int limit,
                                      double vectorWeight, double bm25Weight) throws Exception {
        log.info("混合检索开始: query={}, limit={}, vectorWeight={}, bm25Weight={}",
                query, limit, vectorWeight, bm25Weight);

        // 1. 向量检索（语义搜索）
        float[] queryVector = embeddingService.embed(query);
        List<QdrantService.SearchResult> vectorResults = qdrantService.search(queryVector, limit * 2, 0.3f);

        // 2. 关键词检索（BM25）
        List<BM25Service.BM25Result> bm25Results = bm25Service.search(query, limit * 2);

        // 3. RRF合并（Reciprocal Rank Fusion）
        Map<String, HybridResult> mergedResults = new LinkedHashMap<>();

        // 处理向量检索结果
        for (int i = 0; i < vectorResults.size(); i++) {
            QdrantService.SearchResult r = vectorResults.get(i);
            double rrfScore = 1.0 / (RRF_K + i + 1) * vectorWeight;
            String content = r.payload().get("content");
            String source = r.payload().get("source");

            mergedResults.put(r.id(), new HybridResult(
                    r.id(), rrfScore, content, source, r.score(), 0));
        }

        // 处理关键词检索结果（合并到已有结果）
        for (int i = 0; i < bm25Results.size(); i++) {
            BM25Service.BM25Result r = bm25Results.get(i);
            double rrfScore = 1.0 / (RRF_K + i + 1) * bm25Weight;

            if (mergedResults.containsKey(r.id())) {
                // 已存在，累加分数
                HybridResult existing = mergedResults.get(r.id());
                mergedResults.put(r.id(), new HybridResult(
                        r.id(),
                        existing.score() + rrfScore,
                        existing.content(),
                        existing.source(),
                        existing.vectorScore(),
                        r.score()
                ));
            } else {
                // 新结果
                mergedResults.put(r.id(), new HybridResult(
                        r.id(), rrfScore, r.content(), r.source(), 0, r.score()));
            }
        }

        // 4. 按RRF分数排序，取TopN
        List<HybridResult> results = new ArrayList<>(mergedResults.values());
        results.sort((a, b) -> Double.compare(b.score(), a.score()));

        List<HybridResult> topResults = results.stream()
                .limit(limit)
                .toList();

        log.info("混合检索完成: 返回 {} 条结果", topResults.size());
        return topResults;
    }

    /**
     * 同步文档到BM25索引（用于初始化）
     */
    public void syncToBM25Index(String id, String content, String source) {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("source", source);
        bm25Service.addDocument(id, content, source, metadata);
    }
}
