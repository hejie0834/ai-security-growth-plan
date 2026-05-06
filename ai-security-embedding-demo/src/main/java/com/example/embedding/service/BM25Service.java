package com.example.embedding.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * BM25关键词检索服务
 *
 * 学习要点：
 * 1. BM25是经典的关键词检索算法（搜索引擎的基础）
 * 2. 核心思想：词频(TF) × 逆文档频率(IDF)
 * 3. 优点：精确匹配关键词，速度快
 * 4. 缺点：理解不了语义，"SQL注入"匹配不了"SQL Injection"
 *
 * BM25公式简化理解：
 * - 词频(TF)：一个词在文档中出现越多，该文档越相关
 * - 逆文档频率(IDF)：一个词在越少文档中出现，它越重要（比如"的"出现很多文档，不重要；"SQL注入"只在安全文档出现，很重要）
 * - 文档长度：短文档的相关性应该比长文档高
 */
@Service
public class BM25Service {

    private static final Logger log = LoggerFactory.getLogger(BM25Service.class);

    // BM25参数（标准值）
    private static final double K1 = 1.2;  // 词频饱和参数
    private static final double B = 0.75;  // 文档长度归一化参数

    /**
     * 内存中的文档索引
     * key: 文档ID
     * value: 文档内容和元数据
     */
    private final Map<String, Document> documentIndex = new LinkedHashMap<>();

    /**
     * 文档结构
     */
    public record Document(String id, String content, String source, Map<String, String> metadata) {}

    /**
     * 搜索结果
     */
    public record BM25Result(String id, double score, String content, String source) {}

    /**
     * 添加文档到索引
     */
    public void addDocument(String id, String content, String source, Map<String, String> metadata) {
        documentIndex.put(id, new Document(id, content, source, metadata));
        log.info("BM25索引添加文档: id={}, 内容长度={}", id, content.length());
    }

    /**
     * 批量添加文档
     */
    public void addDocuments(List<Document> documents) {
        for (Document doc : documents) {
            documentIndex.put(doc.id(), doc);
        }
        log.info("BM25索引批量添加 {} 个文档", documents.size());
    }

    /**
     * BM25检索
     *
     * @param query 查询文本
     * @param limit 返回Top几条
     * @return 检索结果（按BM25分数排序）
     */
    public List<BM25Result> search(String query, int limit) {
        if (documentIndex.isEmpty()) {
            log.warn("BM25索引为空，请先添加文档");
            return List.of();
        }

        // 1. 分词（简单实现：按空格和标点分词）
        List<String> queryTerms = tokenize(query);

        // 2. 计算平均文档长度
        double avgDocLength = documentIndex.values().stream()
                .mapToInt(doc -> tokenize(doc.content()).size())
                .average()
                .orElse(0);

        // 3. 计算每个文档的BM25分数
        List<BM25Result> results = new ArrayList<>();
        for (Document doc : documentIndex.values()) {
            double score = calculateBM25Score(queryTerms, doc, avgDocLength);
            if (score > 0) {
                results.add(new BM25Result(doc.id(), score, doc.content(), doc.source()));
            }
        }

        // 4. 按分数降序排序，取TopN
        results.sort((a, b) -> Double.compare(b.score(), a.score()));
        List<BM25Result> topResults = results.stream()
                .limit(limit)
                .toList();

        log.info("BM25检索完成: query={}, 返回 {} 条结果", query, topResults.size());
        return topResults;
    }

    /**
     * 计算单个文档的BM25分数
     */
    private double calculateBM25Score(List<String> queryTerms, Document doc, double avgDocLength) {
        List<String> docTerms = tokenize(doc.content());
        int docLength = docTerms.size();
        double score = 0;

        for (String term : queryTerms) {
            // 词频(TF)：该词在文档中出现的次数
            int tf = Collections.frequency(docTerms, term);

            // 逆文档频率(IDF)：该词在多少文档中出现
            int docsWithTerm = 0;
            for (Document d : documentIndex.values()) {
                if (tokenize(d.content()).contains(term)) {
                    docsWithTerm++;
                }
            }
            double idf = Math.log((documentIndex.size() - docsWithTerm + 0.5) / (docsWithTerm + 0.5) + 1);

            // BM25公式
            double tfNorm = (tf * (K1 + 1)) / (tf + K1 * (1 - B + B * docLength / avgDocLength));
            score += idf * tfNorm;
        }

        return score;
    }

    /**
     * 简单分词器（按空格和标点分词）
     *
     * 学习点：实际项目中会用分词库（如HanLP、jieba），这里简化处理
     */
    private List<String> tokenize(String text) {
        if (text == null || text.isEmpty()) return List.of();

        // 转小写，按非字母数字字符分词
        return Arrays.stream(text.toLowerCase()
                        .split("[^a-zA-Z0-9\u4e00-\u9fa5]"))
                .filter(token -> !token.isEmpty() && token.length() > 1)
                .toList();
    }

    /**
     * 获取索引大小
     */
    public int getIndexSize() {
        return documentIndex.size();
    }

    /**
     * 清空索引
     */
    public void clearIndex() {
        documentIndex.clear();
        log.info("BM25索引已清空");
    }
}
