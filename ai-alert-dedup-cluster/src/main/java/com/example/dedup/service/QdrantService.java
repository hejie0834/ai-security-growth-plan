package com.example.dedup.service;

import com.example.dedup.config.QdrantConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class QdrantService {

    private final QdrantConfig qdrantConfig;
    private final OkHttpClient qdrantHttpClient;
    private final ObjectMapper objectMapper;

    private static final int VECTOR_SIZE = 1024;

    public void ensureCollection() {
        String url = qdrantConfig.getBaseUrl() + "/collections/" + qdrantConfig.getCollection();

        try {
            // 先检查集合是否存在
            Request getRequest = new Request.Builder()
                    .url(url)
                    .get()
                    .build();

            try (Response getResp = qdrantHttpClient.newCall(getRequest).execute()) {
                if (getResp.isSuccessful()) {
                    log.info("Qdrant集合已存在: {}", qdrantConfig.getCollection());
                    return;
                }
            }

            // 创建集合
            ObjectNode createReq = objectMapper.createObjectNode();
            createReq.put("vectors", (String) null);
            ObjectNode vectors = objectMapper.createObjectNode();
            vectors.put("size", VECTOR_SIZE);
            vectors.put("distance", "Cosine");
            createReq.set("vectors", vectors);

            String json = objectMapper.writeValueAsString(createReq);
            HttpBody body = HttpBody.create(json, MediaType.parse("application/json"));

            Request createRequest = new Request.Builder()
                    .url(qdrantConfig.getBaseUrl() + "/collections/" + qdrantConfig.getCollection())
                    .addHeader("Content-Type", "application/json")
                    .put(body)
                    .build();

            try (Response createResp = qdrantHttpClient.newCall(createRequest).execute()) {
                if (createResp.isSuccessful()) {
                    log.info("Qdrant集合创建成功: {}", qdrantConfig.getCollection());
                } else {
                    String err = createResp.body() != null ? createResp.body().string() : "empty";
                    throw new RuntimeException("创建集合失败: " + createResp.code() + " - " + err);
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Qdrant操作异常", e);
        }
    }

    public void upsert(String pointId, float[] vector, Map<String, String> metadata) {
        try {
            ObjectNode point = objectMapper.createObjectNode();
            point.put("id", pointId);

            ArrayNode vectorNode = point.putArray("vector");
            for (float v : vector) {
                vectorNode.add(v);
            }

            ObjectNode payload = point.putObject("payload");
            metadata.forEach(payload::put);
            point.set("payload", payload);

            ObjectNode request = objectMapper.createObjectNode();
            ArrayNode points = request.putArray("points");
            points.add(point);

            String json = objectMapper.writeValueAsString(request);
            HttpBody body = HttpBody.create(json, MediaType.parse("application/json"));

            String url = qdrantConfig.getBaseUrl() + "/collections/"
                    + qdrantConfig.getCollection() + "/points";

            Request httpRequest = new Request.Builder()
                    .url(url)
                    .addHeader("Content-Type", "application/json")
                    .put(body)
                    .build();

            try (Response response = qdrantHttpClient.newCall(httpRequest).execute()) {
                if (!response.isSuccessful()) {
                    String err = response.body() != null ? response.body().string() : "empty";
                    throw new RuntimeException("Qdrant upsert失败: " + response.code() + " - " + err);
                }
                log.debug("向量已存入Qdrant: pointId={}", pointId);
            }
        } catch (IOException e) {
            throw new RuntimeException("Qdrant upsert异常", e);
        }
    }

    public Optional<SearchResult> search(float[] vector, int limit, double scoreThreshold) {
        try {
            ObjectNode request = objectMapper.createObjectNode();

            ArrayNode vectorNode = request.putArray("vector");
            for (float v : vector) {
                vectorNode.add(v);
            }

            request.put("limit", limit);
            request.put("score_threshold", scoreThreshold);
            request.put("with_payload", true);

            String json = objectMapper.writeValueAsString(request);
            HttpBody body = HttpBody.create(json, MediaType.parse("application/json"));

            String url = qdrantConfig.getBaseUrl() + "/collections/"
                    + qdrantConfig.getCollection() + "/points/search";

            Request httpRequest = new Request.Builder()
                    .url(url)
                    .addHeader("Content-Type", "application/json")
                    .post(body)
                    .build();

            try (Response response = qdrantHttpClient.newCall(httpRequest).execute()) {
                if (!response.isSuccessful()) {
                    String err = response.body() != null ? response.body().string() : "empty";
                    throw new RuntimeException("Qdrant search失败: " + response.code() + " - " + err);
                }

                String respBody = response.body().string();
                JsonNode root = objectMapper.readTree(respBody);
                JsonNode results = root.path("result");

                if (results.isArray() && !results.isEmpty()) {
                    JsonNode first = results.get(0);
                    String id = first.path("id").asText();
                    double score = first.path("score").asDouble();
                    return Optional.of(new SearchResult(id, score));
                }

                return Optional.empty();
            }
        } catch (IOException e) {
            throw new RuntimeException("Qdrant search异常", e);
        }
    }

    public record SearchResult(String id, double score) {}
}
