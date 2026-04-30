package com.example.alertsummarizer.service;

import com.example.alertsummarizer.config.LlmConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 大模型调用服务
 * 
 * 复用第1周学的OkHttp调用方式
 * 这里封装了一个通用的chat方法，返回Map方便后续处理
 */
@Service
public class LlmService {

    private static final Logger log = LoggerFactory.getLogger(LlmService.class);
    private final LlmConfig config;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public LlmService(LlmConfig config) {
        this.config = config;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .build();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * 调用大模型，返回结构化结果
     * 
     * @return Map包含：summary, severity, attack_type, suggestion, latency_ms
     */
    public Map<String, Object> analyzeAlert(String alertContent) {
        long startTime = System.currentTimeMillis();
        Map<String, Object> result = new LinkedHashMap<>();

        try {
            String systemPrompt = buildSystemPrompt();
            String userPrompt = "请分析以下安全告警：\n\n" + alertContent;
            String requestBody = objectMapper.writeValueAsString(Map.of(
                    "model", config.getModel(),
                    "messages", new Object[]{
                            Map.of("role", "system", "content", systemPrompt),
                            Map.of("role", "user", "content", userPrompt)
                    },
                    "max_tokens", config.getMaxTokens(),
                    "temperature", config.getTemperature()
            ));

            Request request = new Request.Builder()
                    .url(config.getBaseUrl() + "/chat/completions")
                    .addHeader("Authorization", "Bearer " + config.getApiKey())
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(requestBody, MediaType.parse("application/json")))
                    .build();

            try (Response response = httpClient.newCall(request).execute()) {
                long latency = System.currentTimeMillis() - startTime;

                if (!response.isSuccessful()) {
                    log.error("LLM调用失败: {}", response.code());
                    result.put("error", "API调用失败: " + response.code());
                    result.put("latency_ms", latency);
                    return result;
                }

                String responseBody = response.body().string();
                JsonNode root = objectMapper.readTree(responseBody);
                String content = root.path("choices").get(0).path("message").path("content").asText();

                // 清理markdown标记
                content = cleanJson(content);

                // 解析JSON
                JsonNode analysisNode = objectMapper.readTree(content);
                result.put("severity", analysisNode.path("severity").asText("unknown"));
                result.put("attack_type", analysisNode.path("type").asText("unknown"));
                result.put("summary", analysisNode.path("summary").asText(""));
                result.put("suggestion", analysisNode.path("suggestion").asText(""));
                result.put("latency_ms", latency);
                result.put("model_used", config.getModel());

                // 记录token使用量
                JsonNode usage = root.path("usage");
                if (!usage.isMissingNode()) {
                    result.put("token_used", usage.path("total_tokens").asInt(0));
                }

                log.info("告警分析完成: severity={}, type={}, latency={}ms",
                        result.get("severity"), result.get("attack_type"), latency);
            }
        } catch (Exception e) {
            log.error("LLM调用异常", e);
            result.put("error", e.getMessage());
            result.put("latency_ms", System.currentTimeMillis() - startTime);
        }

        return result;
    }

    private String buildSystemPrompt() {
        return """
                你是一名资深安全分析师，负责分析安全告警。
                请严格按照以下JSON格式返回分析结果，不要包含其他内容：
                {
                  "severity": "high|medium|low",
                  "type": "攻击类型(如sql_injection、xss、command_injection、brute_force、reconnaissance等)",
                  "summary": "一句话描述这个告警的核心内容",
                  "suggestion": "具体的处置建议，包括排查步骤和修复方案"
                }
                判断规则：
                - high: 确认是攻击行为，可能导致数据泄露或系统被入侵
                - medium: 疑似攻击，需要进一步排查
                - low: 可能是误报或低风险操作
                """;
    }

    private String cleanJson(String content) {
        content = content.trim();
        if (content.startsWith("```json")) content = content.substring(7);
        else if (content.startsWith("```")) content = content.substring(3);
        if (content.endsWith("```")) content = content.substring(0, content.length() - 3);
        return content.trim();
    }
}
