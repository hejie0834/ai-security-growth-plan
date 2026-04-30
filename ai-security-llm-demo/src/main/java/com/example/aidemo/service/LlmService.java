package com.example.aidemo.service;

import com.example.aidemo.config.LlmConfig;
import com.example.aidemo.model.AlertAnalysisResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * 大模型调用服务 - 同步模式
 *
 * 学习要点：
 * 1. OkHttp 发送 HTTP POST 请求到大模型 API
 * 2. 构造 OpenAI 兼容格式的请求体（DeepSeek、通义千问、智谱 都兼容这个格式）
 * 3. 解析大模型返回的 JSON
 * 4. 处理超时、异常等边界情况
 * 5. 记录调用耗时，为后续成本优化做准备
 */
@Service
public class LlmService {

    private static final Logger log = LoggerFactory.getLogger(LlmService.class);
    private final LlmConfig config;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public LlmService(LlmConfig config) {
        this.config = config;
        // OkHttp 客户端，设置超时时间
        // 学习点：大模型接口通常响应较慢，超时要设长一些
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)  // 大模型生成需要时间
                .writeTimeout(10, TimeUnit.SECONDS)
                .build();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * 同步调用大模型，分析安全告警
     *
     * @param alertContent 告警原始内容
     * @return 结构化的分析结果
     */
    public AlertAnalysisResponse analyzeAlert(String alertContent) {
        long startTime = System.currentTimeMillis();

        try {
            // 1. 构造 prompt（这是第2周要深入学的内容，这里先用一个基础版）
            String systemPrompt = buildSystemPrompt();
            String userPrompt = buildUserPrompt(alertContent);

            // 2. 构造请求体（OpenAI 兼容格式）
            String requestBody = buildRequestBody(systemPrompt, userPrompt);
            log.info("发送请求到大模型，告警长度: {} 字符", alertContent.length());

            // 3. 发送 HTTP 请求
            Request request = new Request.Builder()
                    .url(config.getBaseUrl() + "/chat/completions")
                    .addHeader("Authorization", "Bearer " + config.getApiKey())
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(requestBody, MediaType.parse("application/json")))
                    .build();

            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    log.error("API调用失败，状态码: {}, 响应: {}", response.code(),
                            response.body() != null ? response.body().string() : "null");
                    return buildErrorResponse("API调用失败: " + response.code());
                }

                String responseBody = response.body().string();
                log.debug("API原始响应: {}", responseBody);

                // 4. 解析返回结果
                AlertAnalysisResponse result = parseResponse(responseBody);
                result.setLatencyMs(System.currentTimeMillis() - startTime);
                result.setModel(config.getModel());

                log.info("分析完成，耗时: {}ms，严重级别: {}", result.getLatencyMs(), result.getSeverity());
                return result;
            }

        } catch (IOException e) {
            log.error("调用大模型异常", e);
            return buildErrorResponse("调用异常: " + e.getMessage());
        }
    }

    /**
     * 直接调用大模型，返回原始文本（用于非安全场景的通用对话）
     */
    public String chat(String systemPrompt, String userMessage) {
        try {
            String requestBody = buildRequestBody(systemPrompt, userMessage);

            Request request = new Request.Builder()
                    .url(config.getBaseUrl() + "/chat/completions")
                    .addHeader("Authorization", "Bearer " + config.getApiKey())
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(requestBody, MediaType.parse("application/json")))
                    .build();

            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    return "API调用失败: " + response.code();
                }
                String responseBody = response.body().string();
                JsonNode root = objectMapper.readTree(responseBody);
                return root.path("choices").get(0).path("message").path("content").asText();
            }
        } catch (Exception e) {
            return "调用异常: " + e.getMessage();
        }
    }

    /**
     * 构造系统提示词
     * 学习点：系统提示词定义了AI的角色和输出格式
     */
    private String buildSystemPrompt() {
        return """
                你是一名资深安全分析师，负责分析安全告警。
                
                请严格按照以下JSON格式返回分析结果，不要包含其他内容：
                {
                  "severity": "high|medium|low",
                  "type": "攻击类型(如sql_injection、xss、command_injection、path_traversal等)",
                  "summary": "一句话描述这个告警的核心内容",
                  "suggestion": "具体的处置建议，包括排查步骤和修复方案"
                }
                
                判断规则：
                - high: 确认是攻击行为，可能导致数据泄露或系统被入侵
                - medium: 疑似攻击，需要进一步排查
                - low: 可能是误报或低风险操作
                """;
    }

    /**
     * 构造用户提示词
     */
    private String buildUserPrompt(String alertContent) {
        return "请分析以下安全告警：\n\n" + alertContent;
    }

    /**
     * 构造 OpenAI 兼容格式的请求体
     * 
     * 学习点：这个格式是行业标准，DeepSeek、通义千问、智谱、OpenAI 都用同样的格式
     * - model: 模型名称
     * - messages: 对话历史（role: system/user/assistant）
     * - max_tokens: 最大生成token数
     * - temperature: 随机性，0=确定性高，1=创造性高
     */
    private String buildRequestBody(String systemPrompt, String userPrompt) throws IOException {
        return objectMapper.writeValueAsString(new java.util.LinkedHashMap<>() {{
            put("model", config.getModel());
            put("messages", new Object[]{
                    new java.util.LinkedHashMap<>() {{ put("role", "system"); put("content", systemPrompt); }},
                    new java.util.LinkedHashMap<>() {{ put("role", "user"); put("content", userPrompt); }}
            });
            put("max_tokens", config.getMaxTokens());
            put("temperature", config.getTemperature());
        }});
    }

    /**
     * 解析大模型返回的JSON
     * 
     * 学习点：大模型返回的结构是固定的
     * {
     *   "choices": [
     *     {
     *       "message": {
     *         "content": "AI生成的文本"
     *       }
     *     }
     *   ],
     *   "usage": {
     *     "prompt_tokens": 100,
     *     "completion_tokens": 50,
     *     "total_tokens": 150
     *   }
     * }
     */
    private AlertAnalysisResponse parseResponse(String responseBody) throws IOException {
        JsonNode root = objectMapper.readTree(responseBody);

        // 提取 content 字段
        String content = root.path("choices").get(0).path("message").path("content").asText();

        // 记录 token 使用量（后续用于成本控制）
        JsonNode usage = root.path("usage");
        if (!usage.isMissingNode()) {
            log.info("Token使用量 - 输入: {}, 输出: {}, 总计: {}",
                    usage.path("prompt_tokens").asInt(),
                    usage.path("completion_tokens").asInt(),
                    usage.path("total_tokens").asInt());
        }

        // 尝试从 content 中解析 JSON
        // 学习点：大模型返回的 content 可能包含 markdown 代码块标记，需要清理
        content = cleanJsonContent(content);

        try {
            return objectMapper.readValue(content, AlertAnalysisResponse.class);
        } catch (Exception e) {
            log.warn("无法解析为结构化JSON，返回原始文本. 内容: {}", content);
            // 如果AI没有返回标准JSON，构造一个降级响应
            AlertAnalysisResponse fallback = new AlertAnalysisResponse();
            fallback.setSeverity("unknown");
            fallback.setType("unknown");
            fallback.setSummary(content);
            fallback.setSuggestion("无法解析AI响应，请人工查看原始内容");
            return fallback;
        }
    }

    /**
     * 清理大模型返回的JSON内容
     * 学习点：大模型有时会返回 ```json ... ``` 包裹的内容，需要清理
     */
    private String cleanJsonContent(String content) {
        content = content.trim();
        // 去掉 markdown 代码块标记
        if (content.startsWith("```json")) {
            content = content.substring(7);
        } else if (content.startsWith("```")) {
            content = content.substring(3);
        }
        if (content.endsWith("```")) {
            content = content.substring(0, content.length() - 3);
        }
        return content.trim();
    }

    /**
     * 构造错误响应
     */
    private AlertAnalysisResponse buildErrorResponse(String errorMsg) {
        AlertAnalysisResponse response = new AlertAnalysisResponse();
        response.setSeverity("error");
        response.setType("error");
        response.setSummary(errorMsg);
        response.setSuggestion("请检查API配置和网络连接");
        return response;
    }
}
