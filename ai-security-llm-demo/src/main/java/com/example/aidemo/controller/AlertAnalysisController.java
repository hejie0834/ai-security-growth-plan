package com.example.aidemo.controller;

import com.example.aidemo.guard.RequestGuard;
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
 * 提供以下接口：
 * 1. POST /api/alert/analyze   - 同步分析（有请求守卫）
 * 2. GET  /api/alert/stream     - 流式分析
 * 3. POST /api/alert/chat       - 通用对话（无守卫，测试用）
 * 4. GET  /api/alert/health     - 健康检查
 *
 * 学习要点：
 * - analyze接口集成了RequestGuard，会过滤非安全相关的请求
 * - stream接口也集成了守卫
 * - chat接口故意不加守卫，用于测试
 */
@RestController
@RequestMapping("/api/alert")
public class AlertAnalysisController {

    private static final Logger log = LoggerFactory.getLogger(AlertAnalysisController.class);
    private final LlmService llmService;
    private final LlmStreamService llmStreamService;
    private final RequestGuard requestGuard;

    public AlertAnalysisController(LlmService llmService,
                                   LlmStreamService llmStreamService,
                                   RequestGuard requestGuard) {
        this.llmService = llmService;
        this.llmStreamService = llmStreamService;
        this.requestGuard = requestGuard;
    }

    /**
     * 同步接口：分析安全告警（集成请求守卫）
     *
     * 请求示例：
     * POST /api/alert/analyze
     * {"alertContent": "[WAF] SQL Injection from 192.168.1.100: GET /api/user?id=1' OR '1'='1 --"}
     *
     * 返回示例：
     * {
     *   "severity": "high",
     *   "type": "sql_injection",
     *   "summary": "检测到SQL注入攻击...",
     *   "suggestion": "1. 封禁IP 2. 检查参数化查询 3. 开启WAF规则"
     * }
     *
     * 被守卫拦截时返回：
     * {
     *   "severity": "rejected",
     *   "type": "out_of_scope",
     *   "summary": "您的问题不属于安全领域",
     *   "suggestion": "我只能回答安全相关的问题..."
     * }
     */
    @PostMapping("/analyze")
    public AlertAnalysisResponse analyze(@RequestBody AlertAnalysisRequest request) {
        String content = request.getAlertContent();
        log.info("收到告警分析请求，内容长度: {}", content.length());

        // 请求守卫检查
        RequestGuard.GuardResult guardResult = requestGuard.check(content);
        if (!guardResult.allowed()) {
            log.info("请求被守卫拦截: {}", guardResult.reason());
            AlertAnalysisResponse rejected = new AlertAnalysisResponse();
            rejected.setSeverity("rejected");
            rejected.setType("out_of_scope");
            rejected.setSummary("您的问题不属于安全领域");
            rejected.setSuggestion(guardResult.reason());
            rejected.setModel("guard");
            rejected.setLatencyMs(0);
            return rejected;
        }

        // 通过守卫，正常分析
        return llmService.analyzeAlert(content);
    }

    /**
     * 流式接口：实时推送分析结果（集成请求守卫）
     *
     * 测试方式：
     * curl -N "http://localhost:8080/api/alert/stream?content=SQL注入告警内容"
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAnalyze(@RequestParam String content) {
        // 请求守卫检查
        RequestGuard.GuardResult guardResult = requestGuard.check(content);
        if (!guardResult.allowed()) {
            log.info("流式请求被守卫拦截: {}", guardResult.reason());
            SseEmitter emitter = new SseEmitter();
            try {
                emitter.send(SseEmitter.event().name("message")
                        .data("抱歉，" + guardResult.reason()));
                emitter.send(SseEmitter.event().name("done").data("[DONE]"));
            } catch (Exception e) {
                log.error("发送拒绝消息失败", e);
            }
            emitter.complete();
            return emitter;
        }

        // 通过守卫，正常流式分析
        String systemPrompt = """
                你是一名资深安全分析师。请分析用户发送的安全告警，用中文回复。
                先给出简要判断，再给出处置建议。
                """;
        return llmStreamService.streamChat(systemPrompt, "请分析以下安全告警：\n\n" + content);
    }

    /**
     * 通用对话接口（故意不加守卫，用于测试）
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
