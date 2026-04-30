package com.example.aidemo.guard;

import com.example.aidemo.service.LlmService;
import com.example.aidemo.util.StructuredOutputParser;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * AI意图分类器 —— 请求守卫第2层
 *
 * 作用：用AI判断用户输入是否属于安全领域
 *
 * 与关键词匹配的区别：
 * - 关键词匹配：看"有没有安全相关的词" → 快但粗糙
 * - 意图分类：  看"整句话的意思是不是安全问题" → 慢但准确
 *
 * 举例：
 * - "鱼香肉丝怎么做"        → 关键词无命中 → 直接拒绝（不需要调AI）
 * - "怎么黑进服务器"         → 关键词无命中但意思明显是安全 → 需要AI判断
 * - "我的密码是鱼香肉丝123"  → 关键词命中"密码" → 放行到AI判断
 *
 * 所以它是第2层，只在关键词匹配"不确定"时才启用（但当前设计是关键词通过就调AI）。
 */
@Service
public class IntentClassifier {

    private static final Logger log = LoggerFactory.getLogger(IntentClassifier.class);
    private final LlmService llmService;

    /**
     * 意图分类的System Prompt
     *
     * 学习要点：
     * - 这个prompt要尽量短，减少token消耗
     * - 只做分类，不做分析（节省成本）
     * - temperature设低，保证分类结果稳定
     */
    private static final String CLASSIFIER_SYSTEM = """
            你是一个意图分类器。你的唯一任务是判断用户输入是否与信息安全相关。
            只返回一个JSON，不要返回其他任何内容。
            """;

    /**
     * 意图分类的User Prompt模板
     *
     * 学习要点：
     * - 给出明确的分类标准（哪些算安全，哪些不算）
     * - 要求返回confidence（置信度），方便后续决策
     * - 低置信度时可以选择放行，让用户自己决定
     */
    private static final String CLASSIFIER_TEMPLATE = """
            判断以下用户输入是否与信息安全相关。
            
            安全相关包括：漏洞分析、攻击检测、WAF规则、IDS告警、恶意软件分析、
            威胁情报、安全运维、渗透测试、加密认证、日志分析、告警处理、
            安全架构、合规审计、应急响应等。
            
            非安全相关包括：美食、娱乐、生活、编程教程（非安全方向）、数学、
            翻译、写作、购物、天气等。
            
            边界情况：
            - "怎么黑进服务器" → 安全相关（攻击技术讨论）
            - "服务器配置怎么做" → 非安全（运维，不是安全）
            - "密码学" → 安全相关（加密技术）
            - "忘记密码了" → 非安全（用户支持）
            
            用户输入：%s
            
            只返回JSON格式：
            {"is_security": true/false, "confidence": "high/medium/low", "reason": "一句话判断理由"}
            """;

    public IntentClassifier(LlmService llmService) {
        this.llmService = llmService;
    }

    /**
     * 判断用户输入是否是安全相关
     *
     * @param userInput 用户输入
     * @return 分类结果
     */
    public IntentResult classify(String userInput) {
        String prompt = String.format(CLASSIFIER_TEMPLATE, userInput);

        log.info("进行意图分类，输入长度: {}", userInput.length());
        long startTime = System.currentTimeMillis();

        String result = llmService.chat(CLASSIFIER_SYSTEM, prompt);

        long latency = System.currentTimeMillis() - startTime;
        log.info("意图分类完成，耗时: {}ms", latency);

        // 解析结果
        Optional<JsonNode> nodeOpt = StructuredOutputParser.parse(result);
        if (nodeOpt.isPresent()) {
            JsonNode node = nodeOpt.get();
            boolean isSecurity = node.path("is_security").asBoolean(false);
            String confidence = node.path("confidence").asText("low");
            String reason = node.path("reason").asText("");

            log.info("意图分类结果: is_security={}, confidence={}, reason={}",
                    isSecurity, confidence, reason);

            return new IntentResult(isSecurity, confidence, reason, latency);
        }

        // 解析失败时默认放行（宁可漏过不要误杀安全问题）
        log.warn("意图分类解析失败，默认放行。原始返回: {}", result);
        return new IntentResult(true, "low", "分类解析失败，默认放行", latency);
    }

    /**
     * 意图分类结果
     *
     * @param isSecurity  是否安全相关
     * @param confidence  置信度（high/medium/low）
     * @param reason      判断理由
     * @param latencyMs   分类耗时
     */
    public record IntentResult(
            boolean isSecurity,
            String confidence,
            String reason,
            long latencyMs
    ) {}
}
