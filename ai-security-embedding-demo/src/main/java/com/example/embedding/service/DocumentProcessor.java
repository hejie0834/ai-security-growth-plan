package com.example.embedding.service;

import com.example.embedding.service.DocumentChunker.DocumentChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.util.*;

/**
 * 文档处理器 - 完整的文档向量化流程
 *
 * 学习要点：
 * 1. 完整流程：读取 → 切片 → Embedding → 存入Qdrant → 同步BM25
 * 2. 批量处理时需要限流（Embedding API有速率限制）
 * 3. 增量更新：只处理新增或变化的文档
 * 4. 元数据管理：每个块都附带来源、章节等信息
 *
 * 流程图：
 * 原始文档 → 文档切片 → 批量Embedding → 存入Qdrant → 同步BM25 → 完成
 */
@Service
public class DocumentProcessor {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessor.class);

    private final DocumentChunker chunker;
    private final EmbeddingService embeddingService;
    private final QdrantService qdrantService;
    private final HybridSearchService hybridSearchService;

    // 记录已处理的文档（用于增量更新）
    private final Map<String, String> processedDocs = new LinkedHashMap<>();

    public DocumentProcessor(DocumentChunker chunker, EmbeddingService embeddingService,
                              QdrantService qdrantService, HybridSearchService hybridSearchService) {
        this.chunker = chunker;
        this.embeddingService = embeddingService;
        this.qdrantService = qdrantService;
        this.hybridSearchService = hybridSearchService;
    }

    /**
     * 处理单个文档（完整流程）
     *
     * @param docId 文档ID
     * @param content 文档内容
     * @param source 文档来源
     * @param strategy 切片策略：paragraph（按段落）、fixed（固定长度）、sliding（滑动窗口）
     * @return 处理结果
     */
    public ProcessResult processDocument(String docId, String content, String source, String strategy) {
        log.info("开始处理文档: docId={}, source={}, strategy={}, 内容长度={}字符",
                docId, source, strategy, content.length());

        long startTime = System.currentTimeMillis();

        // 第1步：文档切片
        List<DocumentChunk> chunks;
        switch (strategy) {
            case "recursive" -> chunks = chunker.chunkRecursive(docId, content, source, 256, 32);
            case "fixed" -> chunks = chunker.chunkByFixedSize(docId, content, source, 256, 32);
            case "paragraph" -> chunks = chunker.chunkByParagraph(docId, content, source);
            default -> chunks = chunker.chunkRecursive(docId, content, source, 256, 32);  // 默认用递归分块
        }

        if (chunks.isEmpty()) {
            log.warn("文档切片为空: docId={}", docId);
            return new ProcessResult(docId, 0, 0, 0, "切片为空");
        }

        log.info("文档切片完成: {} 块", chunks.size());

        // 第2步：批量Embedding
        List<String> texts = chunks.stream().map(DocumentChunk::content).toList();
        List<float[]> vectors;

        try {
            vectors = embeddingService.embedBatch(texts);
            log.info("批量Embedding完成: {} 个向量", vectors.size());
        } catch (Exception e) {
            log.error("批量Embedding失败，尝试逐条处理: {}", e.getMessage());
            vectors = new ArrayList<>();
            for (String text : texts) {
                try {
                    vectors.add(embeddingService.embed(text));
                } catch (Exception ex) {
                    log.error("单条Embedding失败，跳过: {}", ex.getMessage());
                }
            }
        }

        // 第3步：存入Qdrant + 同步BM25
        int stored = 0;
        for (int i = 0; i < chunks.size() && i < vectors.size(); i++) {
            DocumentChunk chunk = chunks.get(i);
            float[] vector = vectors.get(i);

            try {
                // 存入Qdrant
                Map<String, String> payload = new LinkedHashMap<>(chunk.metadata());
                payload.put("content", chunk.content());
                qdrantService.upsert(chunk.chunkId(), vector, payload);

                // 同步到BM25索引
                hybridSearchService.syncToBM25Index(chunk.chunkId(), chunk.content(), source);

                stored++;
            } catch (Exception e) {
                log.error("存储向量失败: chunkId={}", chunk.chunkId(), e);
            }
        }

        // 记录已处理
        processedDocs.put(docId, md5(content));

        long latency = System.currentTimeMillis() - startTime;
        log.info("文档处理完成: docId={}, 总块数={}, 已存储={}, 耗时={}ms",
                docId, chunks.size(), stored, latency);

        return new ProcessResult(docId, chunks.size(), stored, latency, "success");
    }

    /**
     * 增量处理（只处理新增或变化的文档）
     *
     * 学习点：
     * - 用MD5 hash判断文档是否有变化
     * - 没有变化的文档直接跳过，节省API调用和时间
     */
    public ProcessResult processIfChanged(String docId, String content, String source, String strategy) {
        String currentHash = md5(content);
        String lastHash = processedDocs.get(docId);

        if (currentHash.equals(lastHash)) {
            log.info("文档未变化，跳过: docId={}", docId);
            return new ProcessResult(docId, 0, 0, 0, "skipped_unchanged");
        }

        return processDocument(docId, content, source, strategy);
    }

    /**
     * 获取已处理文档列表
     */
    public Map<String, String> getProcessedDocs() {
        return new LinkedHashMap<>(processedDocs);
    }

    /**
     * MD5 hash
     */
    private String md5(String content) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(content.getBytes());
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(content.hashCode());
        }
    }

    /**
     * 处理结果
     */
    public record ProcessResult(String docId, int totalChunks, int storedChunks,
                                 long latencyMs, String status) {}
}
