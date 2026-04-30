package com.example.aidemo.guard;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 请求守卫 —— 混合方案（推荐）
 *
 * 作用：在真正处理用户请求之前，先判断请求是否合法
 *
 * 两层过滤架构：
 *
 *   用户输入
 *       │
 *       ▼
 *   ┌─────────────────────────────────┐
 *   │  第1层：关键词规则过滤（微秒级）    │  ← 快速拦截明显的非安全问题
 *   │  包含安全关键词？                  │
 *   │  - 否 → 直接拒绝（不调API，省钱）  │
 *   │  - 是 → 进入下一层                 │
 *   └─────────────────────────────────┘
 *       │
 *       ▼
 *   ┌─────────────────────────────────┐
 *   │  第2层：AI意图分类（1-2秒）        │  ← 处理边界模糊的情况
 *   │  AI判断是否安全相关？              │
 *   │  - 否（高置信度）→ 拒绝           │
 *   │  - 是 或 不确定  → 放行           │
 *   └─────────────────────────────────┘
 *       │
 *       ▼
 *   正常的安全分析流程
 *
 * 为什么用混合方案？
 * 1. 关键词过滤快且免费，能拦截80%的明显无关问题
 * 2. AI意图分类慢但准确，处理剩余20%的边界情况
 * 3. 两者结合，既保证速度又保证准确性
 */
@Service
public class RequestGuard {

    private static final Logger log = LoggerFactory.getLogger(RequestGuard.class);

    private final SecurityKeywordChecker keywordChecker;
    private final IntentClassifier intentClassifier;

    public RequestGuard(SecurityKeywordChecker keywordChecker, IntentClassifier intentClassifier) {
        this.keywordChecker = keywordChecker;
        this.intentClassifier = intentClassifier;
    }

    /**
     * 检查用户请求是否应该被处理
     *
     * @param userInput 用户输入
     * @return GuardResult，包含是否放行和拒绝原因
     */
    public GuardResult check(String userInput) {
        if (userInput == null || userInput.isBlank()) {
            return GuardResult.blocked("输入不能为空");
        }

        log.info("请求守卫开始检查，输入长度: {}", userInput.length());

        // ========== 第1层：关键词快速检查 ==========
        boolean keywordPassed = keywordChecker.mightBeSecurity(userInput);

        if (!keywordPassed) {
            log.info("第1层拦截：未命中安全关键词，直接拒绝");
            return GuardResult.blocked(
                    "您的问题似乎不属于安全领域。我只能回答安全相关的问题，" +
                    "如漏洞分析、告警处理、WAF规则、威胁情报等。",
                    "keyword_filter"
            );
        }

        log.info("第1层通过：命中安全关键词，进入AI意图分类");

        // ========== 第2层：AI意图分类 ==========
        IntentClassifier.IntentResult intent = intentClassifier.classify(userInput);

        if (!intent.isSecurity() && "high".equals(intent.confidence())) {
            log.info("第2层拦截：AI判断非安全问题（高置信度），拒绝");
            return GuardResult.blocked(
                    "我只能回答安全相关的问题。" + intent.reason(),
                    "intent_classifier"
            );
        }

        // 通过检查
        log.info("请求守卫检查通过，放行处理");
        return GuardResult.pass();
    }

    /**
     * 守卫检查结果
     *
     * @param allowed     是否放行
     * @param reason      拒绝原因（放行时为null）
     * @param blockedBy   被谁拦截的（keyword_filter / intent_classifier）
     */
    public record GuardResult(
            boolean allowed,
            String reason,
            String blockedBy
    ) {
        public static GuardResult pass() {
            return new GuardResult(true, null, null);
        }

        public static GuardResult blocked(String reason, String blockedBy) {
            return new GuardResult(false, reason, blockedBy);
        }

        public static GuardResult blocked(String reason) {
            return new GuardResult(false, reason, "unknown");
        }
    }
}
