package com.example.embedding.service;

import com.example.embedding.config.EmbeddingConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Embedding服务 - 把文本转成向量
 *
 * 学习要点：
 * 1. 调用Embedding API，把文本转成float数组
 * 2. 支持单条和批量转换
 * 3. 处理API返回的向量数据
 *
 * API格式（OpenAI兼容）：
 * POST /v1/embeddings
 * {"model": "BAAI/bge-m3", "input": "文本内容"}
 *
 * 返回：
 * {"data": [{"embedding": [0.123, -0.456, ...]}]}
 */
@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);
    private final EmbeddingConfig config;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public EmbeddingService(EmbeddingConfig config) {
        this.config = config;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * 把单条文本转成向量
     *
     * @param text 要转换的文本
     * @return 向量（float数组）
     */
    public float[] embed(String text) {
        try {
            String requestBody = objectMapper.writeValueAsString(java.util.Map.of(
                    "model", config.getModel(),
                    "input", text
            ));

            Request request = new Request.Builder()
                    .url(config.getBaseUrl() + "/embeddings")
                    .addHeader("Authorization", "Bearer " + config.getApiKey())
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(requestBody, MediaType.parse("application/json")))
                    .build();

            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    log.error("Embedding API调用失败: {}", response.code());
                    throw new RuntimeException("Embedding API调用失败: " + response.code());
                }

                String responseBody = response.body().string();
                JsonNode root = objectMapper.readTree(responseBody);
                JsonNode embeddingArray = root.path("data").get(0).path("embedding");

                float[] vector = new float[embeddingArray.size()];
                for (int i = 0; i < embeddingArray.size(); i++) {
                    vector[i] = (float) embeddingArray.get(i).asDouble();
                }

                log.info("Embedding完成，维度: {}, 文本长度: {} 字符", vector.length, text.length());
                return vector;
            }
        } catch (IOException e) {
            log.error("Embedding调用异常", e);
            throw new RuntimeException("Embedding调用异常: " + e.getMessage());
        }
    }

    /**
     * 批量把文本转成向量
     *
     * @param texts 文本列表
     * @return 向量列表
     */
    public List<float[]> embedBatch(List<String> texts) {
        try {
            String requestBody = objectMapper.writeValueAsString(java.util.Map.of(
                    "model", config.getModel(),
                    "input", texts
            ));

            Request request = new Request.Builder()
                    .url(config.getBaseUrl() + "/embeddings")
                    .addHeader("Authorization", "Bearer " + config.getApiKey())
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(requestBody, MediaType.parse("application/json")))
                    .build();

            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    throw new RuntimeException("Embedding API调用失败: " + response.code());
                }

                String responseBody = response.body().string();
                JsonNode root = objectMapper.readTree(responseBody);
                JsonNode dataArray = root.path("data");

                List<float[]> vectors = new java.util.ArrayList<>();
                for (int i = 0; i < dataArray.size(); i++) {
                    JsonNode embeddingArray = dataArray.get(i).path("embedding");
                    float[] vector = new float[embeddingArray.size()];
                    for (int j = 0; j < embeddingArray.size(); j++) {
                        vector[j] = (float) embeddingArray.get(j).asDouble();
                    }
                    vectors.add(vector);
                }

                log.info("批量Embedding完成，{} 条文本", texts.size());
                return vectors;
            }
        } catch (IOException e) {
            log.error("批量Embedding调用异常", e);
            throw new RuntimeException("批量Embedding调用异常: " + e.getMessage());
        }
    }
}
