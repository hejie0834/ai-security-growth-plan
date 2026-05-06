package com.example.embedding.controller;

import com.example.embedding.service.EmbeddingService;
import com.example.embedding.service.QdrantService;
import com.example.embedding.service.QdrantService.SearchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 向量搜索接口
 *
 * 提供以下接口：
 * 1. POST /api/vector/embed        - 文本转向量（查看Embedding结果）
 * 2. POST /api/vector/insert       - 插入一条知识到向量库
 * 3. POST /api/vector/search       - 相似度搜索
 * 4. POST /api/vector/init-sample  - 初始化示例数据
 *
 * 学习点：
 * - embed接口让你直观看到Embedding的结果（一串数字）
 * - insert接口演示如何把知识存入向量库
 * - search接口演示如何做相似度搜索
 */
@RestController
@RequestMapping("/api/vector")
public class VectorSearchController {

    private static final Logger log = LoggerFactory.getLogger(VectorSearchController.class);
    private final EmbeddingService embeddingService;
    private final QdrantService qdrantService;

    public VectorSearchController(EmbeddingService embeddingService, QdrantService qdrantService) {
        this.embeddingService = embeddingService;
        this.qdrantService = qdrantService;
    }

    /**
     * 文本转向量（查看Embedding结果）
     * POST /api/vector/embed
     * {"text": "SQL注入攻击"}
     *
     * 返回向量的前10个数字，让你直观感受Embedding的效果
     */
    @PostMapping("/embed")
    public Map<String, Object> embed(@RequestBody Map<String, String> request) {
        String text = request.getOrDefault("text", "");
        log.info("Embedding请求: {}", text);

        float[] vector = embeddingService.embed(text);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", text);
        result.put("dimension", vector.length);

        // 只展示前10个数字，避免返回太长
        List<Float> preview = new ArrayList<>();
        for (int i = 0; i < Math.min(10, vector.length); i++) {
            preview.add(vector[i]);
        }
        result.put("vector_preview", preview);
        result.put("model", "BAAI/bge-m3");

        return result;
    }

    /**
     * 插入一条知识到向量库
     * POST /api/vector/insert
     * {"content": "SQL注入防护：使用参数化查询，不要拼接SQL字符串", "source": "安全手册"}
     */
    @PostMapping("/insert")
    public Map<String, Object> insert(@RequestBody Map<String, String> request) throws Exception {
        String content = request.getOrDefault("content", "");
        String source = request.getOrDefault("source", "unknown");

        // 1. 文本转向量
        float[] vector = embeddingService.embed(content);

        // 2. 存入Qdrant
        String id = UUID.randomUUID().toString();
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("content", content);
        payload.put("source", source);
        payload.put("created_at", java.time.LocalDateTime.now().toString());

        qdrantService.upsert(id, vector, payload);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("content", content);
        result.put("dimension", vector.length);
        result.put("status", "inserted");

        return result;
    }

    /**
     * 相似度搜索
     * POST /api/vector/search
     * {"query": "怎么防止SQL注入", "limit": 3, "threshold": 0.5}
     */
    @PostMapping("/search")
    public Map<String, Object> search(@RequestBody Map<String, Object> request) throws Exception {
        String query = (String) request.getOrDefault("query", "");
        int limit = request.containsKey("limit") ? (int) request.get("limit") : 3;
        float threshold = request.containsKey("threshold") ? ((Number) request.get("threshold")).floatValue() : 0.5f;

        log.info("相似度搜索: query={}, limit={}, threshold={}", query, limit, threshold);

        // 1. 把查询文本转向量
        float[] queryVector = embeddingService.embed(query);

        // 2. 在Qdrant中搜索
        List<SearchResult> results = qdrantService.search(queryVector, limit, threshold);

        // 3. 组装返回
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("query", query);
        response.put("limit", limit);
        response.put("threshold", threshold);
        response.put("results_count", results.size());

        List<Map<String, Object>> resultList = new ArrayList<>();
        for (SearchResult r : results) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", r.id());
            item.put("score", String.format("%.4f", r.score()));
            item.put("content", r.payload().get("content"));
            item.put("source", r.payload().get("source"));
            resultList.add(item);
        }
        response.put("results", resultList);

        return response;
    }

    /**
     * 初始化安全知识示例数据
     * POST /api/vector/init-sample
     *
     * 插入10条安全知识，用于测试相似度搜索
     */
    @PostMapping("/init-sample")
    public Map<String, Object> initSampleData() throws Exception {
        // 创建Collection
        qdrantService.createCollectionIfNotExists();

        // 示例安全知识数据
        List<Map<String, String>> sampleData = List.of(
                Map.of("content", "SQL注入防护：使用参数化查询，不要拼接SQL字符串。所有用户输入必须经过验证和转义。", "source", "安全编码手册"),
                Map.of("content", "XSS攻击防护：对所有用户输入进行HTML编码，设置Content-Security-Policy响应头。", "source", "安全编码手册"),
                Map.of("content", "CSRF攻击防护：使用Token验证机制，每个表单提交时验证Token的有效性。", "source", "安全编码手册"),
                Map.of("content", "暴力破解防护：设置登录失败次数限制，超过5次锁定账号15分钟。使用验证码。", "source", "安全运维手册"),
                Map.of("content", "文件上传漏洞防护：限制上传文件类型，检查文件头，禁止执行上传目录的脚本。", "source", "安全运维手册"),
                Map.of("content", "SQL注入是一种代码注入技术，用于攻击数据驱动的应用程序。攻击者通过插入恶意SQL语句来操纵数据库。", "source", "漏洞百科"),
                Map.of("content", "WAF（Web应用防火墙）可以检测和阻止常见的Web攻击，如SQL注入、XSS、CSRF等。", "source", "安全设备手册"),
                Map.of("content", "IDS（入侵检测系统）监控网络流量，识别可疑活动并发出告警。", "source", "安全设备手册"),
                Map.of("content", "安全日志分析：定期审查系统日志，关注异常登录、权限变更、文件修改等事件。", "source", "安全运维手册"),
                Map.of("content", "网络分段隔离：将关键系统放在独立的网络区域，限制横向移动。", "source", "安全架构指南")
        );

        // 批量转向量并插入
        List<String> texts = sampleData.stream().map(d -> d.get("content")).toList();
        List<float[]> vectors = embeddingService.embedBatch(texts);

        int inserted = 0;
        for (int i = 0; i < sampleData.size(); i++) {
            String id = UUID.randomUUID().toString();
            Map<String, String> payload = new LinkedHashMap<>();
            payload.put("content", sampleData.get(i).get("content"));
            payload.put("source", sampleData.get(i).get("source"));
            payload.put("created_at", java.time.LocalDateTime.now().toString());

            qdrantService.upsert(id, vectors.get(i), payload);
            inserted++;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("inserted_count", inserted);
        result.put("collection", "security_knowledge");
        result.put("message", "示例数据初始化完成，可以开始搜索");

        return result;
    }

    /**
     * 健康检查
     */
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok", "service", "ai-security-embedding-demo");
    }
}
