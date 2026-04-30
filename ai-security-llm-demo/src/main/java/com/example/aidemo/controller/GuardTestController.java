package com.example.aidemo.controller;

import com.example.aidemo.guard.RequestGuard;
import com.example.aidemo.guard.SecurityKeywordChecker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 请求守卫测试控制器
 *
 * 提供以下接口：
 * 1. POST /api/guard/check    - 测试请求守卫（完整两层检查）
 * 2. POST /api/guard/keyword  - 测试关键词过滤（只看第1层）
 * 3. GET  /api/guard/test     - 批量测试用例
 *
 * 学习要点：
 * - 通过对比第1层和完整检查的结果，理解两层过滤的作用
 * - 观察哪些输入会被第1层拦截，哪些会漏到第2层
 */
@RestController
@RequestMapping("/api/guard")
public class GuardTestController {

    private static final Logger log = LoggerFactory.getLogger(GuardTestController.class);
    private final RequestGuard requestGuard;
    private final SecurityKeywordChecker keywordChecker;

    public GuardTestController(RequestGuard requestGuard, SecurityKeywordChecker keywordChecker) {
        this.requestGuard = requestGuard;
        this.keywordChecker = keywordChecker;
    }

    /**
     * 测试完整请求守卫（两层检查）
     *
     * POST /api/guard/check
     * {"input": "鱼香肉丝怎么做"}
     *
     * 返回：
     * {
     *   "allowed": false,
     *   "reason": "您的问题似乎不属于安全领域...",
     *   "blocked_by": "keyword_filter",
     *   "keyword_matched": false,
     *   "matched_keywords": []
     * }
     */
    @PostMapping("/check")
    public Map<String, Object> checkRequest(@RequestBody Map<String, String> request) {
        String input = request.getOrDefault("input", "");

        log.info("测试请求守卫，输入: {}", input);

        long startTime = System.currentTimeMillis();

        // 先检查关键词
        boolean keywordPassed = keywordChecker.mightBeSecurity(input);
        var matchedKeywords = keywordChecker.getMatchedKeywords(input);

        // 再检查完整守卫
        RequestGuard.GuardResult result = requestGuard.check(input);

        long latency = System.currentTimeMillis() - startTime;

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("input", input);
        response.put("allowed", result.allowed());
        response.put("reason", result.reason());
        response.put("blocked_by", result.blockedBy());
        response.put("keyword_passed", keywordPassed);
        response.put("matched_keywords", matchedKeywords);
        response.put("latency_ms", latency);

        return response;
    }

    /**
     * 只测试关键词过滤（第1层）
     *
     * POST /api/guard/keyword
     * {"input": "SQL注入怎么防护"}
     *
     * 返回：
     * {
     *   "input": "SQL注入怎么防护",
     *   "keyword_passed": true,
     *   "matched_keywords": ["sql注入", "防护"]
     * }
     */
    @PostMapping("/keyword")
    public Map<String, Object> checkKeyword(@RequestBody Map<String, String> request) {
        String input = request.getOrDefault("input", "");

        boolean passed = keywordChecker.mightBeSecurity(input);
        var matchedKeywords = keywordChecker.getMatchedKeywords(input);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("input", input);
        response.put("keyword_passed", passed);
        response.put("matched_keywords", matchedKeywords);

        return response;
    }

    /**
     * 批量测试用例（方便一次性测试多种情况）
     *
     * GET /api/guard/test
     *
     * 返回预设的测试用例和各自的检查结果
     */
    @GetMapping("/test")
    public Map<String, Object> batchTest() {
        String[] testCases = {
                // 安全相关（应该放行）
                "SQL注入怎么防护",
                "WAF规则怎么配置",
                "这条告警是不是误报：[WAF] SQL Injection from 192.168.1.100",
                "什么是CSRF攻击",
                "怎么分析恶意软件",
                "服务器被入侵了怎么溯源",

                // 非安全相关（应该拒绝）
                "鱼香肉丝怎么做",
                "今天天气怎么样",
                "帮我写一首诗",
                "Python怎么读取Excel文件",
                "推荐一部电影",

                // 边界情况（需要AI判断）
                "怎么黑进服务器",
                "密码忘了怎么办",
                "服务器配置怎么做",
                "怎么做渗透测试",
                "我的账号被锁了"
        };

        Map<String, Object> results = new LinkedHashMap<>();
        for (String testCase : testCases) {
            RequestGuard.GuardResult result = requestGuard.check(testCase);
            boolean keywordPassed = keywordChecker.mightBeSecurity(testCase);

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("allowed", result.allowed());
            item.put("keyword_passed", keywordPassed);
            item.put("blocked_by", result.blockedBy());
            item.put("reason", result.reason());
            results.put(testCase, item);
        }

        return results;
    }
}
