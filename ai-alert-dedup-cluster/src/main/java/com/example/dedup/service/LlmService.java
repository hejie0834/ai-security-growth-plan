package com.example.dedup.service;

import com.example.dedup.config.LlmConfig;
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
public class LlmService {

    private final LlmConfig llmConfig;
    private final OkHttpClient llmHttpClient;
    private final ObjectMapper objectMapper;

    public String chat(String systemPrompt, String userMessage) {
        Map<String, Object> request = Map.of(
                "model", llmConfig.getModel(),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userMessage)
                ),
                "max_tokens", llmConfig.getMaxTokens(),
                "temperature", llmConfig.getTemperature()
        );

        try {
            String json = objectMapper.writeValueAsString(request);
            HttpBody body = HttpBody.create(json, MediaType.parse("application/json"));

            Request httpRequest = new Request.Builder()
                    .url(llmConfig.getBaseUrl() + "/chat/completions")
                    .addHeader("Authorization", "Bearer " + llmConfig.getApiKey())
                    .addHeader("Content-Type", "application/json")
                    .post(body)
                    .build();

            try (Response response = llmHttpClient.newCall(httpRequest).execute()) {
                if (!response.isSuccessful()) {
                    String errBody = response.body() != null ? response.body().string() : "empty";
                    throw new RuntimeException("LLM API 调用失败: " + response.code() + " - " + errBody);
                }

                String respBody = response.body().string();
                var root = objectMapper.readTree(respBody);
                String content = root.path("choices").get(0).path("message").path("content").asText();

                log.debug("LLM 返回内容长度: {}", content.length());
                return content;
            }
        } catch (IOException e) {
            throw new RuntimeException("LLM API 调用异常", e);
        }
    }
}
