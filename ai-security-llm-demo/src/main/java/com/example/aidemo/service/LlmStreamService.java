package com.example.aidemo.service;

import com.example.aidemo.config.LlmConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 大模型调用服务 - 流式模式（SSE）
 *
 * 学习要点：
 * 1. 为什么要流式？—— 大模型生成一段文字需要几秒，如果等全部生成完再返回，用户要干等。
 *    流式模式下，模型每生成一小段就立刻推给前端，用户体验好很多。
 *    你在 ChatGPT/DeepSeek 网页上看到的"打字机效果"就是这么实现的。
 *
 * 2. 技术原理：
 *    - 前端用 EventSource 或 fetch + ReadableStream 接收
 *    - 后端用 SSE (Server-Sent Events) 推送
 *    - 大模型 API 设置 stream=true，返回的是逐行的 JSON（每个是一小段文字）
 *
 * 3. 关键代码：
 *    - 请求体加 "stream": true
 *    - 逐行读取响应（每行格式：data: {"choices":[{"delta":{"content":"你"}}]}）
 *    - 通过 SseEmitter 实时推送给前端
 */
@Service
public class LlmStreamService {

    private static final Logger log = LoggerFactory.getLogger(LlmStreamService.class);
    private final LlmConfig config;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final ExecutorService executor = Executors.newCachedThreadPool();

    public LlmStreamService(LlmConfig config) {
        this.config = config;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS) // 流式响应需要更长超时
                .build();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * 流式调用大模型
     *
     * @param systemPrompt 系统提示词
     * @param userMessage  用户消息
     * @return SseEmitter，Spring会自动把写入的数据推送给前端
     */
    public SseEmitter streamChat(String systemPrompt, String userMessage) {
        // 超时时间设长一些，流式响应可能持续几十秒
        SseEmitter emitter = new SseEmitter(120_000L);

        // 异步执行，不阻塞主线程
        executor.submit(() -> {
            try {
                // 1. 构造请求体，注意 stream=true
                String requestBody = objectMapper.writeValueAsString(new java.util.LinkedHashMap<>() {{
                    put("model", config.getModel());
                    put("messages", new Object[]{
                            new java.util.LinkedHashMap<>() {{ put("role", "system"); put("content", systemPrompt); }},
                            new java.util.LinkedHashMap<>() {{ put("role", "user"); put("content", userMessage); }}
                    });
                    put("max_tokens", config.getMaxTokens());
                    put("temperature", config.getTemperature());
                    put("stream", true);  // 关键：开启流式
                }});

                Request request = new Request.Builder()
                        .url(config.getBaseUrl() + "/chat/completions")
                        .addHeader("Authorization", "Bearer " + config.getApiKey())
                        .addHeader("Content-Type", "application/json")
                        .post(RequestBody.create(requestBody, MediaType.parse("application/json")))
                        .build();

                log.info("开始流式调用大模型...");

                try (Response response = httpClient.newCall(request).execute()) {
                    if (!response.isSuccessful()) {
                        emitter.send(SseEmitter.event().name("error").data("API调用失败: " + response.code()));
                        emitter.complete();
                        return;
                    }

                    // 2. 逐行读取流式响应
                    // 学习点：大模型流式返回的格式是：
                    // data: {"id":"xxx","choices":[{"delta":{"content":"你"},"index":0}]}
                    // data: {"id":"xxx","choices":[{"delta":{"content":"好"},"index":0}]}
                    // data: [DONE]  ← 结束标记
                    BufferedReader reader = new BufferedReader(
                            new InputStreamReader(response.body().byteStream()));

                    String line;
                    StringBuilder fullContent = new StringBuilder();

                    while ((line = reader.readLine()) != null) {
                        if (line.isEmpty()) continue;

                        // 3. 解析每一行
                        if (line.startsWith("data: ")) {
                            String data = line.substring(6).trim();

                            // 结束标记
                            if ("[DONE]".equals(data)) {
                                log.info("流式响应结束，完整内容长度: {}", fullContent.length());
                                emitter.send(SseEmitter.event().name("done").data("[DONE]"));
                                break;
                            }

                            try {
                                // 4. 提取 delta.content（增量内容）
                                var root = objectMapper.readTree(data);
                                var choices = root.path("choices");
                                if (choices.isArray() && choices.size() > 0) {
                                    var delta = choices.get(0).path("delta");
                                    if (delta.has("content")) {
                                        String content = delta.path("content").asText();
                                        fullContent.append(content);

                                        // 5. 推送给前端
                                        emitter.send(SseEmitter.event()
                                                .name("message")
                                                .data(content));
                                    }
                                }
                            } catch (Exception e) {
                                log.warn("解析流式数据失败: {}", data, e);
                            }
                        }
                    }

                    reader.close();
                }

                emitter.complete();
                log.info("流式调用完成");

            } catch (IOException e) {
                log.error("流式调用异常", e);
                try {
                    emitter.send(SseEmitter.event().name("error").data("调用异常: " + e.getMessage()));
                } catch (IOException ex) {
                    // ignore
                }
                emitter.completeWithError(e);
            }
        });

        // 注册超时和完成回调
        emitter.onTimeout(() -> log.warn("SSE超时"));
        emitter.onCompletion(() -> log.debug("SSE完成"));

        return emitter;
    }
}
