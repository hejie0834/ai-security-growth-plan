package com.example.aidemo.service;

import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 安全场景Prompt模板库
 *
 * 学习要点：
 * 1. 每个模板都包含：角色设定 + 任务描述 + 输出格式 + 判断标准
 * 2. 使用 %s 占位符，方便动态插入用户输入
 * 3. 所有模板都要求返回JSON格式，便于Java解析
 * 4. temperature根据场景不同而不同（分析类用0.1，生成类用0.3）
 *
 * 使用方式：
 *   String prompt = promptTemplates.getTemplate("alert_analysis", alertContent);
 *   String result = llmService.chat(systemPrompt, prompt);
 */
@Service
public class PromptTemplateService {

    /**
     * 获取指定场景的完整prompt
     *
     * @param templateName 模板名称
     * @param userInput 用户输入（告警内容、payload等）
     * @return 完整的user prompt
     */
    public String getTemplate(String templateName, String userInput) {
        return switch (templateName) {
            case "alert_analysis"       -> alertAnalysis(userInput);
            case "payload_analysis"     -> payloadAnalysis(userInput);
            case "log_summary"          -> logSummary(userInput);
            case "threat_intel"         -> threatIntelExtract(userInput);
            case "waf_rule"             -> wafRuleGeneration(userInput);
            case "event_report"         -> eventReport(userInput);
            case "dedup_judge"          -> deduplicationJudge(userInput);
            case "vuln_assess"          -> vulnerabilityAssess(userInput);
            default -> generalAnalysis(userInput);
        };
    }

    /**
     * 获取指定场景的system prompt
     */
    public String getSystemPrompt(String templateName) {
        return switch (templateName) {
            case "alert_analysis"       -> ALERT_ANALYSIS_SYSTEM;
            case "payload_analysis"     -> PAYLOAD_ANALYSIS_SYSTEM;
            case "log_summary"          -> LOG_SUMMARY_SYSTEM;
            case "threat_intel"         -> THREAT_INTEL_SYSTEM;
            case "waf_rule"             -> WAF_RULE_SYSTEM;
            case "event_report"         -> EVENT_REPORT_SYSTEM;
            case "dedup_judge"          -> DEDUP_JUDGE_SYSTEM;
            case "vuln_assess"          -> VULN_ASSESS_SYSTEM;
            default -> GENERAL_SYSTEM;
        };
    }

    /**
     * 获取指定场景的推荐temperature
     */
    public double getTemperature(String templateName) {
        return switch (templateName) {
            case "alert_analysis", "dedup_judge", "vuln_assess" -> 0.1;
            case "waf_rule" -> 0.0;
            case "log_summary" -> 0.2;
            case "payload_analysis", "threat_intel", "event_report" -> 0.3;
            default -> 0.3;
        };
    }

    // ========== 1. 告警分析（最常用）==========

    private static final String ALERT_ANALYSIS_SYSTEM = """
            你是一名资深安全分析师，负责分析安全告警。
            请严格按照指定的JSON格式返回分析结果，不要包含任何其他文字。
            """;

    private String alertAnalysis(String input) {
        return """
                请分析以下安全告警，返回JSON格式结果。
                
                告警内容：
                %s
                
                请严格按照以下JSON格式返回，不要包含其他文字：
                {
                  "severity": "high|medium|low",
                  "type": "攻击类型（如sql_injection、xss、command_injection、path_traversal、brute_force、reconnaissance等）",
                  "source_ip": "来源IP地址",
                  "target": "攻击目标（URL路径或端口）",
                  "summary": "一句话摘要（不超过50字）",
                  "suggestion": "处置建议（包含排查步骤和修复方案）",
                  "false_positive_probability": "high|medium|low"
                }
                
                判断标准：
                - severity=high: 确认是攻击行为，可能导致数据泄露或系统被入侵
                - severity=medium: 疑似攻击，需要进一步排查确认
                - severity=low: 可能是误报或低风险操作
                
                示例：
                输入：[WAF] SQL Injection detected from 192.168.1.100: GET /api/user?id=1' OR '1'='1 --
                输出：{"severity":"high","type":"sql_injection","source_ip":"192.168.1.100","target":"/api/user","summary":"检测到SQL注入攻击，攻击者通过URL参数注入永真条件","suggestion":"1.立即封禁IP 192.168.1.100 2.检查/api/user接口是否使用了参数化查询 3.开启WAF的SQL注入防护规则","false_positive_probability":"low"}
                """.formatted(input);
    }

    // ========== 2. 攻击payload分析 ==========

    private static final String PAYLOAD_ANALYSIS_SYSTEM = """
            你是一名渗透测试专家，擅长分析各种攻击payload。
            请详细分析payload的攻击原理，并生成对应的防护规则。
            """;

    private String payloadAnalysis(String input) {
        return """
                请分析以下攻击payload，返回JSON格式结果。
                
                payload：
                %s
                
                请严格按照以下JSON格式返回：
                {
                  "attack_type": "攻击类型",
                  "payload": "原始payload",
                  "decoded_payload": "解码后的payload（如有URL编码/Base64编码）",
                  "explanation": "攻击原理说明（通俗易懂）",
                  "impact": "可能造成的影响",
                  "waf_regex": "建议的WAF正则规则",
                  "fix_suggestion": "代码修复建议"
                }
                """.formatted(input);
    }

    // ========== 3. 日志摘要 ==========

    private static final String LOG_SUMMARY_SYSTEM = """
            你是一名安全运维工程师，擅长从大量日志中提取关键信息。
            请用最简洁的语言概括日志内容。
            """;

    private String logSummary(String input) {
        return """
                请将以下安全日志压缩成一句话摘要（不超过50字）。
                
                日志内容：
                %s
                
                规则：
                - 保留关键信息：时间、来源IP、攻击类型、目标
                - 去掉冗余信息：时间戳格式、HTTP版本号等
                - 使用中文，简洁明了
                
                只返回一句话，不要返回JSON或其他格式。
                """.formatted(input);
    }

    // ========== 4. 威胁情报提取 ==========

    private static final String THREAT_INTEL_SYSTEM = """
            你是一名威胁情报分析师，擅长从非结构化文本中提取IOC（入侵指标）。
            请准确提取所有可识别的威胁指标。
            """;

    private String threatIntelExtract(String input) {
        return """
                请从以下文本中提取IOC（入侵指标），返回JSON格式。
                
                文本内容：
                %s
                
                请严格按照以下JSON格式返回：
                {
                  "iocs": [
                    {
                      "type": "ip|domain|url|hash|email",
                      "value": "指标值",
                      "confidence": "high|medium|low",
                      "context": "在文中出现的上下文"
                    }
                  ],
                  "threat_actor": "攻击者/组织名称（如有，否则填null）",
                  "campaign": "攻击活动名称（如有，否则填null）",
                  "ttp": ["MITRE ATT&CK战术ID列表（如T1190、T1059等）"]
                }
                """.formatted(input);
    }

    // ========== 5. WAF规则生成 ==========

    private static final String WAF_RULE_SYSTEM = """
            你是一名WAF规则专家，精通ModSecurity、Naxsi等WAF引擎的规则语法。
            请生成精确、低误报的防护规则。
            """;

    private String wafRuleGeneration(String input) {
        return """
                根据以下攻击payload，生成ModSecurity WAF规则。
                
                攻击payload：
                %s
                
                请严格按照以下JSON格式返回：
                {
                  "rule_id": 10001,
                  "rule": "完整的ModSecurity规则（SecRule格式）",
                  "regex": "正则表达式部分",
                  "description": "规则描述",
                  "test_cases": [
                    {"input": "恶意payload示例", "should_match": true},
                    {"input": "正常请求示例", "should_match": false}
                  ]
                }
                
                要求：
                - 规则要尽量精确，减少误报
                - 提供至少2个测试用例（1个恶意、1个正常）
                - 规则ID从10001开始
                """.formatted(input);
    }

    // ========== 6. 安全事件报告 ==========

    private static final String EVENT_REPORT_SYSTEM = """
            你是一名安全事件响应专家，擅长撰写专业的安全事件报告。
            请生成结构清晰、内容准确的事件报告。
            """;

    private String eventReport(String input) {
        return """
                根据以下告警信息，生成一份简要的安全事件报告。
                
                告警信息：
                %s
                
                请严格按照以下JSON格式返回：
                {
                  "event_id": "事件编号（格式：INC-YYYY-NNNN）",
                  "title": "事件标题（简短描述）",
                  "severity": "P0|P1|P2|P3",
                  "timeline": [
                    {"time": "时间", "event": "事件描述"}
                  ],
                  "affected_assets": ["受影响资产列表"],
                  "root_cause": "根因分析",
                  "containment": "遏制措施",
                  "recovery": "恢复措施",
                  "lessons_learned": "经验教训"
                }
                
                严重级别定义：
                - P0: 重大安全事件，数据泄露或系统瘫痪
                - P1: 严重安全事件，需要立即响应
                - P2: 一般安全事件，需要在4小时内响应
                - P3: 低风险事件，可以在24小时内处理
                """.formatted(input);
    }

    // ========== 7. 告警去重判断 ==========

    private static final String DEDUP_JUDGE_SYSTEM = """
            你是一名安全分析师，擅长判断安全告警之间的关联性。
            请准确判断两条告警是否属于同一攻击事件。
            """;

    private String deduplicationJudge(String input) {
        return """
                请判断以下两条告警是否属于同一攻击事件。
                
                %s
                
                请严格按照以下JSON格式返回：
                {
                  "same_event": true,
                  "confidence": "high|medium|low",
                  "reason": "判断依据（详细说明）",
                  "suggested_merge": true,
                  "merged_summary": "如果合并，一句话概括这组告警"
                }
                
                判断标准：
                - 同一来源IP + 相同攻击类型 → 大概率同一事件
                - 同一攻击者不同攻击阶段（如扫描后跟暴力破解）→ 同一事件
                - 不同来源IP、不同攻击类型 → 不同事件
                """.formatted(input);
    }

    // ========== 8. 漏洞评估 ==========

    private static final String VULN_ASSESS_SYSTEM = """
            你是一名漏洞评估专家，擅长分析漏洞的风险等级和影响范围。
            请给出专业的漏洞评估结果。
            """;

    private String vulnerabilityAssess(String input) {
        return """
                请评估以下漏洞的风险等级。
                
                漏洞信息：
                %s
                
                请严格按照以下JSON格式返回：
                {
                  "cve_id": "CVE编号（如有，否则填null）",
                  "cvss_score": 8.5,
                  "severity": "critical|high|medium|low",
                  "affected_component": "受影响组件",
                  "exploitability": "利用难度（简单/中等/困难）",
                  "impact": "影响范围",
                  "remediation": "修复建议",
                  "workaround": "临时缓解措施"
                }
                
                CVSS评分参考：
                - 9.0-10.0: critical
                - 7.0-8.9: high
                - 4.0-6.9: medium
                - 0.1-3.9: low
                """.formatted(input);
    }

    // ========== 9. 通用分析（兜底）==========

    private static final String GENERAL_SYSTEM = """
            你是一名安全专家，请根据用户的问题给出专业、准确的回答。
            """;

    private String generalAnalysis(String input) {
        return """
                请分析以下内容：
                %s
                """.formatted(input);
    }

    /**
     * 获取所有可用的模板名称和描述
     */
    public Map<String, String> getAvailableTemplates() {
        return Map.of(
                "alert_analysis",    "告警分析 - 分析安全告警，判断类型和严重级别",
                "payload_analysis",  "攻击payload分析 - 解析攻击原理，生成WAF规则",
                "log_summary",       "日志摘要 - 将安全日志压缩成一句话",
                "threat_intel",      "威胁情报提取 - 从文本中提取IOC指标",
                "waf_rule",          "WAF规则生成 - 根据攻击payload生成防护规则",
                "event_report",      "安全事件报告 - 生成专业的事件报告",
                "dedup_judge",       "告警去重判断 - 判断两条告警是否属于同一事件",
                "vuln_assess",       "漏洞评估 - 评估漏洞风险等级"
        );
    }
}
