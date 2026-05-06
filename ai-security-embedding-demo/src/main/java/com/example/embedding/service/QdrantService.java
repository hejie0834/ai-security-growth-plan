package com.example.embedding.service;

import com.example.embedding.config.EmbeddingConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Qdrant向量数据库服务（REST API方式）
 *
 * 学习要点：
 * 1. 用HTTP REST API操作Qdrant（比gRPC Client更简单）
 * 2. 创建Collection、插入向量、相似度搜索
 * 3. 理解Qdrant的核心概念
 *
 * Qdrant REST API：
 * - PUT  /collections/{name}           创建Collection
 * - PUT  /collections/{name}/points    插入向量
 * - POST /collections/{name}/points/search  相似度搜索
 */
@Service
public class QdrantService {

    private static final Logger log = LoggerFactory.getLogger(QdrantService.class);
    private final EmbeddingConfig config;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public QdrantService(EmbeddingConfig config) {
        this.config = config;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build();
        this.objectMapper = new ObjectMapper();
    }

    private String baseUrl() {
        return "http://" + config.getQdrantHost() + ":" + config.getQdrantPort();
    }

    /**
     * 创建Collection（如果不存在）
     *
     * 学习点：
     * - vectors.size: 向量维度，必须和Embedding模型一致（BGE-M3是1024）
     * - vectors.distance: 相似度计算方式，Cosine最常用
     */
    public void createCollectionIfNotExists() throws Exception {
        String collectionName = config.getCollection();

        // 先检查Collection是否存在
        Request checkRequest = new Request.Builder()
                .url(baseUrl() + "/collections/" + collectionName)
                .get()
                .build();

        try (Response checkResponse = httpClient.newCall(checkRequest).execute()) {
            if (checkResponse.isSuccessful()) {
                log.info("Collection已存在: {}", collectionName);
                return;
            }
        }

        // 创建Collection
        String body = objectMapper.writeValueAsString(Map.of(
                "vectors", Map.of(
                        "size", config.getDimension(),
                        "distance", "Cosine"
                )
        ));

        Request createRequest = new Request.Builder()
                .url(baseUrl() + "/collections/" + collectionName)
                .put(RequestBody.create(body, MediaType.parse("application/json")))
                .build();

        try (Response response = httpClient.newCall(createRequest).execute()) {
            if (response.isSuccessful()) {
                log.info("Collection创建成功: {}, 维度: {}", collectionName, config.getDimension());
            } else {
                log.error("Collection创建失败: {}", response.body().string());
            }
        }
    }

    /**
     * 插入一条向量
     *
     * @param id 向量ID（UUID字符串）
     * @param vector 向量数据
     * @param payload 元数据
     */
    public void upsert(String id, float[] vector, Map<String, String> payload) throws Exception {
        // 构造points格式
        List<Double> vectorList = new ArrayList<>();
        for (float f : vector) vectorList.add((double) f);

        Map<String, Object> point = new LinkedHashMap<>();
        point.put("id", id);
        point.put("vector", vectorList);
        point.put("payload", payload);

        String body = objectMapper.writeValueAsString(Map.of("points", List.of(point)));

        Request request = new Request.Builder()
                .url(baseUrl() + "/collections/" + config.getCollection() + "/points")
                .put(RequestBody.create(body, MediaType.parse("application/json")))
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (response.isSuccessful()) {
                log.info("向量插入成功: id={}", id);
            } else {
                log.error("向量插入失败: {}", response.body().string());
            }
        }
    }

    /**
     * 相似度搜索
     *
     * @param queryVector 查询向量
     * @param limit 返回Top几条
     * @param scoreThreshold 最低相似度阈值
     * @return 搜索结果列表
     */
    public List<SearchResult> search(float[] queryVector, int limit, float scoreThreshold) throws Exception {
        List<Double> vectorList = new ArrayList<>();
        for (float f : queryVector) vectorList.add((double) f);

        String body = objectMapper.writeValueAsString(Map.of(
                "vector", vectorList,
                "limit", limit,
                "score_threshold", scoreThreshold,
                "with_payload", true
        ));

        Request request = new Request.Builder()
                .url(baseUrl() + "/collections/" + config.getCollection() + "/points/search")
                .post(RequestBody.create(body, MediaType.parse("application/json")))
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                log.error("搜索失败: {}", response.body().string());
                return List.of();
            }

            String responseBody = response.body().string();
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode resultArray = root.path("result");

            List<SearchResult> results = new ArrayList<>();
            for (JsonNode item : resultArray) {
                String id = item.path("id").asText();
                float score = (float) item.path("score").asDouble();

                Map<String, String> payload = new HashMap<>();
                JsonNode payloadNode = item.path("payload");
                if (payloadNode.isObject()) {
                    var fields = payloadNode.fields();
                    while (fields.hasNext()) {
                        var entry = fields.next();
                        payload.put(entry.getKey(), entry.getValue().asText());
                    }
                }

                results.add(new SearchResult(id, score, payload));
            }

            log.info("相似度搜索完成，返回 {} 条结果", results.size());
            return results;
        }
    }

    /**
     * 搜索结果
     */
    public record SearchResult(String id, float score, Map<String, String> payload) {}
}
