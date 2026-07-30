package com.example.dedup.service;

import com.example.dedup.config.LlmConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmbeddingService {

    private final LlmConfig llmConfig;
    private final OkHttpClient llmHttpClient;
    private final ObjectMapper objectMapper;

    public float[] embed(String text) {
        Map<String, Object> request = Map.of(
                "model", llmConfig.getEmbeddingModel(),
                "input", List.of(text)
        );

        try {
            String json = objectMapper.writeValueAsString(request);
            HttpBody body = HttpBody.create(json, MediaType.parse("application/json"));

            HttpUrl url = HttpUrl.parse(llmConfig.getBaseUrl() + "/embeddings");
            Request httpRequest = new Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer " + llmConfig.getApiKey())
                    .addHeader("Content-Type", "application/json")
                    .post(body)
                    .build();

            try (Response response = llmHttpClient.newCall(httpRequest).execute()) {
                if (!response.isSuccessful()) {
                    String errBody = response.body() != null ? response.body().string() : "empty";
                    throw new RuntimeException("Embedding API 调用失败: " + response.code() + " - " + errBody);
                }

                String respBody = response.body().string();
                JsonNode root = objectMapper.readTree(respBody);
                JsonNode embeddingNode = root.path("data").get(0).path("embedding");

                float[] vector = new float[embeddingNode.size()];
                for (int i = 0; i < embeddingNode.size(); i++) {
                    vector[i] = (float) embeddingNode.get(i).asDouble();
                }

                log.debug("Embedding 维度: {}", vector.length);
                return vector;
            }
        } catch (IOException e) {
            throw new RuntimeException("Embedding API 调用异常", e);
        }
    }
}
