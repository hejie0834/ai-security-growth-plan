package com.example.aidemo.controller;

import com.example.aidemo.service.LlmService;
import com.example.aidemo.service.PromptTemplateService;
import com.example.aidemo.util.StructuredOutputParser;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 提示词工程测试控制器
 *
 * 提供以下接口：
 * 1. POST /api/prompt/test        - 测试指定模板
 * 2. GET  /api/prompt/templates   - 查看所有可用模板
 * 3. POST /api/prompt/compare     - 对比不同prompt的效果
 * 4. POST /api/prompt/few-shot    - 测试Few-shot Prompting
 *
 * 学习要点：
 * - 通过对比不同prompt的效果，理解prompt设计的重要性
 * - 通过查看解析结果，理解结构化输出的处理流程
 */
@RestController
@RequestMapping("/api/prompt")
public class PromptTestController {

    private static final Logger log = LoggerFactory.getLogger(PromptTestController.class);
    private final LlmService llmService;
    private final PromptTemplateService promptTemplates;

    public PromptTestController(LlmService llmService, PromptTemplateService promptTemplates) {
        this.llmService = llmService;
        this.promptTemplates = promptTemplates;
    }

    /**
     * 测试指定的prompt模板
     *
     * 请求示例：
     * POST /api/prompt/test
     * {
     *   "template": "alert_analysis",
     *   "input": "[WAF] SQL Injection from 192.168.1.100: GET /api/user?id=1' OR '1'='1 --"
     * }
     *
     * 返回示例：
     * {
     *   "raw_output": "AI的原始返回",
     *   "parsed": true,
     *   "data": {"severity":"high","type":"sql_injection",...},
     *   "missing_fields": [],
     *   "template": "alert_analysis",
     *   "temperature": 0.1,
     *   "latency_ms": 2345
     * }
     */
    @PostMapping("/test")
    public Map<String, Object> testTemplate(@RequestBody Map<String, String> request) {
        String templateName = request.getOrDefault("template", "alert_analysis");
        String input = request.getOrDefault("input", "");

        log.info("测试prompt模板: {}, 输入长度: {}", templateName, input.length());

        long startTime = System.currentTimeMillis();

        // 1. 获取模板
        String systemPrompt = promptTemplates.getSystemPrompt(templateName);
        String userPrompt = promptTemplates.getTemplate(templateName, input);
        double temperature = promptTemplates.getTemperature(templateName);

        // 2. 调用大模型（这里需要临时修改temperature，简单处理直接用默认值）
        String rawOutput = llmService.chat(systemPrompt, userPrompt);

        long latency = System.currentTimeMillis() - startTime;

        // 3. 解析输出
        String[] requiredFields = getRequiredFields(templateName);
        StructuredOutputParser.ParseResult result =
                StructuredOutputParser.parseAndValidate(rawOutput, requiredFields);

        // 4. 构造返回
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("template", templateName);
        response.put("temperature", temperature);
        response.put("raw_output", rawOutput);
        response.put("parsed", result.isSuccess() || result.isPartialSuccess());
        response.put("valid", result.isSuccess());
        response.put("data", result.getData());
        response.put("missing_fields", result.getMissingFields());
        response.put("error", result.getErrorMessage());
        response.put("latency_ms", latency);

        return response;
    }

    /**
     * 查看所有可用的prompt模板
     *
     * GET /api/prompt/templates
     */
    @GetMapping("/templates")
    public Map<String, String> listTemplates() {
        return promptTemplates.getAvailableTemplates();
    }

    /**
     * 对比Zero-shot和Few-shot的效果
     *
     * POST /api/prompt/compare
     * {
     *   "input": "[WAF] XSS detected: POST /api/comment body=<script>alert(1)</script>"
     * }
     */
    @PostMapping("/compare")
    public Map<String, Object> comparePrompts(@RequestBody Map<String, String> request) {
        String input = request.getOrDefault("input", "");

        long startTime = System.currentTimeMillis();

        // Zero-shot：不给示例
        String zeroShotSystem = "你是一名安全分析师。请分析告警并返回JSON。";
        String zeroShotUser = """
                请分析以下安全告警，返回JSON格式：
                {"severity":"high|medium|low","type":"攻击类型","summary":"摘要","suggestion":"建议"}
                
                告警：%s
                """.formatted(input);
        String zeroShotResult = llmService.chat(zeroShotSystem, zeroShotUser);

        // Few-shot：给2个示例
        String fewShotSystem = "你是一名安全分析师。请按照示例格式分析告警。";
        String fewShotUser = """
                示例1：
                输入：[WAF] SQL Injection from 192.168.1.100: GET /api/user?id=1' OR '1'='1 --
                输出：{"severity":"high","type":"sql_injection","summary":"SQL注入攻击，通过URL参数注入永真条件","suggestion":"1.封禁IP 2.检查参数化查询 3.开启WAF规则"}
                
                示例2：
                输入：[IDS] Port scan from 10.0.0.50: ports 22,80,443 scanned
                输出：{"severity":"medium","type":"reconnaissance","summary":"端口扫描，来源IP扫描了3个常见端口","suggestion":"1.检查来源IP历史行为 2.临时封禁 3.确认防火墙规则"}
                
                现在请分析：
                输入：%s
                输出：
                """.formatted(input);
        String fewShotResult = llmService.chat(fewShotSystem, fewShotUser);

        long latency = System.currentTimeMillis() - startTime;

        // 解析两种结果
        var zeroParsed = StructuredOutputParser.parseAndValidate(zeroShotResult, "severity", "type", "summary");
        var fewParsed = StructuredOutputParser.parseAndValidate(fewShotResult, "severity", "type", "summary");

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("input", input);
        response.put("latency_ms", latency);

        Map<String, Object> zeroShot = new LinkedHashMap<>();
        zeroShot.put("raw", zeroShotResult);
        zeroShot.put("parsed_successfully", zeroParsed.isSuccess());
        zeroShot.put("data", zeroParsed.getData());
        response.put("zero_shot", zeroShot);

        Map<String, Object> fewShot = new LinkedHashMap<>();
        fewShot.put("raw", fewShotResult);
        fewShot.put("parsed_successfully", fewParsed.isSuccess());
        fewShot.put("data", fewParsed.getData());
        response.put("few_shot", fewShot);

        return response;
    }

    /**
     * 测试Few-shot Prompting（自定义示例）
     *
     * POST /api/prompt/few-shot
     * {
     *   "examples": "示例1：...\n输出：...\n\n示例2：...\n输出：...",
     *   "input": "要分析的内容"
     * }
     */
    @PostMapping("/few-shot")
    public Map<String, Object> testFewShot(@RequestBody Map<String, String> request) {
        String examples = request.getOrDefault("examples", "");
        String input = request.getOrDefault("input", "");

        String systemPrompt = "你是一名安全分析师。请按照示例格式分析。";
        String userPrompt = """
                %s
                
                现在请分析：
                输入：%s
                输出：
                """.formatted(examples, input);

        long startTime = System.currentTimeMillis();
        String result = llmService.chat(systemPrompt, userPrompt);
        long latency = System.currentTimeMillis() - startTime;

        var parsed = StructuredOutputParser.parseAndValidate(result, "severity");

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("raw_output", result);
        response.put("parsed", parsed.isSuccess());
        response.put("data", parsed.getData());
        response.put("latency_ms", latency);

        return response;
    }

    /**
     * 获取模板的必填字段列表
     */
    private String[] getRequiredFields(String templateName) {
        return switch (templateName) {
            case "alert_analysis"   -> new String[]{"severity", "type", "summary", "suggestion"};
            case "payload_analysis" -> new String[]{"attack_type", "explanation", "waf_regex"};
            case "waf_rule"         -> new String[]{"rule_id", "rule", "regex"};
            case "threat_intel"     -> new String[]{"iocs"};
            case "event_report"     -> new String[]{"event_id", "title", "severity"};
            case "dedup_judge"      -> new String[]{"same_event", "reason"};
            case "vuln_assess"      -> new String[]{"severity", "remediation"};
            default                 -> new String[]{};
        };
    }
}
