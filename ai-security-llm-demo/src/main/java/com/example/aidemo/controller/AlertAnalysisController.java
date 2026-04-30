package com.example.aidemo.controller;

import com.example.aidemo.model.AlertAnalysisRequest;
import com.example.aidemo.model.AlertAnalysisResponse;
import com.example.aidemo.service.LlmService;
import com.example.aidemo.service.LlmStreamService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/**
 * AI安全告警分析控制器
 *
 * 提供两个接口：
 * 1. POST /api/alert/analyze   - 同步分析（等AI全部生成完再返回）
 * 2. GET  /api/alert/stream     - 流式分析（实时推送生成内容）
 *
 * 学习点：实际产品中，流式接口更常用，用户体验更好。
 * 同步接口适合后端内部调用（比如从Kafka消费告警后调用）。
 */
@RestController
@RequestMapping("/api/alert")
public class AlertAnalysisController {

    private static final Logger log = LoggerFactory.getLogger(AlertAnalysisController.class);
    private final LlmService llmService;
    private final LlmStreamService llmStreamService;

    public AlertAnalysisController(LlmService llmService, LlmStreamService llmStreamService) {
        this.llmService = llmService;
        this.llmStreamService = llmStreamService;
    }

    /**
     * 同步接口：分析安全告警
     *
     * 请求示例：
     * POST /api/alert/analyze
     * Content-Type: application/json
     * {
     *   "alertContent": "2024-01-15 10:23:45 [WAF] SQL Injection detected from 192.168.1.100: GET /api/user?id=1' OR '1'='1 --"
     * }
     *
     * 返回示例：
     * {
     *   "severity": "high",
     *   "type": "sql_injection",
     *   "summary": "检测到SQL注入攻击，攻击者通过URL参数注入永真条件",
     *   "suggestion": "1. 立即封禁IP 192.168.1.100\n2. 检查/api/user接口是否使用了参数化查询\n3. 开启WAF的SQL注入防护规则"
     * }
     */
    @PostMapping("/analyze")
    public AlertAnalysisResponse analyze(@RequestBody AlertAnalysisRequest request) {
        log.info("收到告警分析请求，告警内容长度: {}", request.getAlertContent().length());
        return llmService.analyzeAlert(request.getAlertContent());
    }

    /**
     * 流式接口：实时推送分析结果
     *
     * 测试方式（用curl）：
     * curl -N http://localhost:8080/api/alert/stream?content=SQL注入告警内容
     *
     * 前端用 JavaScript：
     * const es = new EventSource('/api/alert/stream?content=xxx');
     * es.addEventListener('message', (e) => { document.body.innerHTML += e.data; });
     * es.addEventListener('done', () => { es.close(); });
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAnalyze(@RequestParam String content) {
        String systemPrompt = """
                你是一名资深安全分析师。请分析用户发送的安全告警，用中文回复。
                先给出简要判断，再给出处置建议。
                """;
        return llmStreamService.streamChat(systemPrompt, "请分析以下安全告警：\n\n" + content);
    }

    /**
     * 通用对话接口（非安全场景，用于测试）
     */
    @PostMapping("/chat")
    public Map<String, String> chat(@RequestBody Map<String, String> request) {
        String message = request.getOrDefault("message", "");
        String result = llmService.chat("你是一个有帮助的AI助手", message);
        return Map.of("reply", result);
    }

    /**
     * 健康检查接口
     */
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok", "service", "ai-security-llm-demo");
    }
}
