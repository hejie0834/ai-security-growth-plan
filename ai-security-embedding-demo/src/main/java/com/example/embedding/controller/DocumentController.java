package com.example.embedding.controller;

import com.example.embedding.service.DocumentProcessor;
import com.example.embedding.service.DocumentProcessor.ProcessResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 文档处理接口
 *
 * 提供以下接口：
 * 1. POST /api/document/process        - 处理单个文档
 * 2. POST /api/document/process-sample - 处理示例安全知识文档
 * 3. GET  /api/document/processed      - 查看已处理文档列表
 *
 * 学习点：
 * - process接口：手动提交文档进行向量化
 * - process-sample接口：一键处理预置的安全知识文档
 * - 处理完成后，可以用 /api/vector/search/hybrid 搜索
 */
@RestController
@RequestMapping("/api/document")
public class DocumentController {

    private static final Logger log = LoggerFactory.getLogger(DocumentController.class);
    private final DocumentProcessor documentProcessor;

    public DocumentController(DocumentProcessor documentProcessor) {
        this.documentProcessor = documentProcessor;
    }

    /**
     * 处理单个文档
     * POST /api/document/process
     * {
     *   "doc_id": "waf-guide",
     *   "content": "# WAF配置指南\n\n## SQL注入防护\n...",
     *   "source": "安全运维手册",
     *   "strategy": "paragraph"
     * }
     *
     * strategy选项：paragraph（按段落）、fixed（固定长度）、sliding（滑动窗口）
     */
    @PostMapping("/process")
    public Map<String, Object> processDocument(@RequestBody Map<String, String> request) {
        String docId = request.getOrDefault("doc_id", "doc-" + System.currentTimeMillis());
        String content = request.getOrDefault("content", "");
        String source = request.getOrDefault("source", "unknown");
        String strategy = request.getOrDefault("strategy", "paragraph");

        log.info("收到文档处理请求: docId={}, strategy={}", docId, strategy);

        ProcessResult result = documentProcessor.processDocument(docId, content, source, strategy);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("doc_id", result.docId());
        response.put("total_chunks", result.totalChunks());
        response.put("stored_chunks", result.storedChunks());
        response.put("latency_ms", result.latencyMs());
        response.put("status", result.status());
        response.put("strategy", strategy);
        response.put("message", "文档处理完成，可以使用 /api/vector/search/hybrid 搜索");

        return response;
    }

    /**
     * 处理示例安全知识文档（一键初始化）
     * POST /api/document/process-sample
     *
     * 处理10篇预置的安全知识文档，建立完整的安全知识库
     */
    @PostMapping("/process-sample")
    public Map<String, Object> processSampleDocuments() throws Exception {
        log.info("开始处理示例安全知识文档...");

        // 确保Qdrant Collection存在
        // qdrantService在DocumentProcessor内部已注入

        List<Map<String, String>> documents = getSampleDocuments();
        List<Map<String, Object>> results = new ArrayList<>();
        int totalChunks = 0;
        int totalStored = 0;
        long totalLatency = 0;

        for (Map<String, String> doc : documents) {
            ProcessResult result = documentProcessor.processDocument(
                    doc.get("id"), doc.get("content"), doc.get("source"), "paragraph");

            Map<String, Object> docResult = new LinkedHashMap<>();
            docResult.put("doc_id", result.docId());
            docResult.put("chunks", result.totalChunks());
            docResult.put("stored", result.storedChunks());
            docResult.put("latency_ms", result.latencyMs());
            results.add(docResult);

            totalChunks += result.totalChunks();
            totalStored += result.storedChunks();
            totalLatency += result.latencyMs();
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "success");
        response.put("documents_processed", documents.size());
        response.put("total_chunks", totalChunks);
        response.put("total_stored", totalStored);
        response.put("total_latency_ms", totalLatency);
        response.put("details", results);
        response.put("message", "安全知识库初始化完成，可以使用 /api/vector/search/hybrid 搜索");

        return response;
    }

    /**
     * 查看已处理文档列表
     * GET /api/document/processed
     */
    @GetMapping("/processed")
    public Map<String, Object> getProcessedDocs() {
        Map<String, String> processed = documentProcessor.getProcessedDocs();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("count", processed.size());
        response.put("documents", processed);
        return response;
    }

    /**
     * 健康检查
     */
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok", "service", "document-processor");
    }

    /**
     * 预置的安全知识文档（10篇）
     *
     * 学习点：实际项目中，这些文档从文件系统或数据库读取
     * 这里为了方便学习，直接硬编码
     */
    private List<Map<String, String>> getSampleDocuments() {
        return List.of(
                Map.of("id", "doc-sql-injection", "source", "安全编码手册", "content",
                        "# SQL注入防护\n\n" +
                        "## 概述\n\n" +
                        "SQL注入是一种代码注入技术，攻击者通过在输入字段中插入恶意SQL语句来操纵数据库。" +
                        "这是最常见的Web安全漏洞之一，可能导致数据泄露、数据篡改甚至系统被完全控制。\n\n" +
                        "## 攻击原理\n\n" +
                        "攻击者在用户输入中插入SQL代码，如 `' OR '1'='1 --`，如果应用程序直接拼接SQL字符串，" +
                        "这些恶意代码会被数据库执行，从而绕过认证或获取未授权数据。\n\n" +
                        "## 防护方案\n\n" +
                        "### 1. 使用参数化查询\n\n" +
                        "所有数据库查询必须使用参数化查询（PreparedStatement），绝对不要拼接SQL字符串。" +
                        "参数化查询会将用户输入作为参数处理，而不是SQL代码的一部分。\n\n" +
                        "### 2. 输入验证\n\n" +
                        "对所有用户输入进行严格的验证，使用白名单策略。只允许预期的字符和格式通过。\n\n" +
                        "### 3. 最小权限原则\n\n" +
                        "数据库账户只授予必要的最小权限，禁止使用root或sa等高权限账户连接数据库。"),

                Map.of("id", "doc-xss-protection", "source", "安全编码手册", "content",
                        "# XSS攻击防护\n\n" +
                        "## 概述\n\n" +
                        "跨站脚本攻击（XSS）是一种将恶意脚本注入到网页中的攻击方式。" +
                        "当其他用户访问该页面时，恶意脚本会在其浏览器中执行。\n\n" +
                        "## 攻击类型\n\n" +
                        "### 存储型XSS\n\n" +
                        "恶意脚本存储在服务器端（如数据库），当用户访问页面时从服务器加载并执行。" +
                        "常见于评论、论坛帖子等用户生成内容的场景。\n\n" +
                        "### 反射型XSS\n\n" +
                        "恶意脚本通过URL参数传递，服务器将其反射回页面。" +
                        "常见于搜索结果页、错误消息等场景。\n\n" +
                        "## 防护方案\n\n" +
                        "### 1. 输出编码\n\n" +
                        "对所有用户输入进行HTML编码后再输出，将特殊字符转换为HTML实体。\n\n" +
                        "### 2. Content-Security-Policy\n\n" +
                        "设置CSP响应头，限制页面可以加载和执行的脚本来源。\n\n" +
                        "### 3. 输入过滤\n\n" +
                        "对用户输入进行过滤，移除或转义HTML标签和JavaScript代码。"),

                Map.of("id", "doc-csrf-protection", "source", "安全编码手册", "content",
                        "# CSRF攻击防护\n\n" +
                        "## 概述\n\n" +
                        "跨站请求伪造（CSRF）是一种利用用户已登录状态，诱使其执行非预期操作的攻击方式。" +
                        "攻击者通过伪造请求，让用户在不知情的情况下执行操作。\n\n" +
                        "## 攻击原理\n\n" +
                        "用户登录网站A后，浏览器保存了网站A的Cookie。" +
                        "此时如果用户访问恶意网站B，网站B可以伪造向网站A发送的请求，" +
                        "浏览器会自动带上网站A的Cookie，服务器无法区分这是用户主动操作还是伪造请求。\n\n" +
                        "## 防护方案\n\n" +
                        "### 1. CSRF Token\n\n" +
                        "为每个表单生成唯一的Token，提交时验证Token的有效性。" +
                        "Token应该与用户会话绑定，每次使用后失效。\n\n" +
                        "### 2. SameSite Cookie\n\n" +
                        "设置Cookie的SameSite属性为Strict或Lax，防止跨站请求携带Cookie。\n\n" +
                        "### 3. 验证Referer\n\n" +
                        "检查请求的Referer头，确保请求来自可信的域名。"),

                Map.of("id", "doc-brute-force", "source", "安全运维手册", "content",
                        "# 暴力破解防护\n\n" +
                        "## 概述\n\n" +
                        "暴力破解是一种通过穷举所有可能的密码组合来获取系统访问权限的攻击方式。" +
                        "攻击者使用自动化工具尝试大量用户名和密码组合。\n\n" +
                        "## 常见场景\n\n" +
                        "- SSH登录暴力破解\n" +
                        "- Web应用登录页面暴力破解\n" +
                        "- API接口暴力破解\n\n" +
                        "## 防护方案\n\n" +
                        "### 1. 登录失败次数限制\n\n" +
                        "设置登录失败次数限制，超过5次锁定账号15分钟。" +
                        "同时记录失败日志，便于后续分析。\n\n" +
                        "### 2. 验证码\n\n" +
                        "在登录页面添加验证码，防止自动化工具批量尝试。\n\n" +
                        "### 3. IP封禁\n\n" +
                        "对短时间内多次失败的IP进行临时封禁，如5分钟内失败10次则封禁1小时。\n\n" +
                        "### 4. 双因素认证\n\n" +
                        "启用双因素认证（2FA），即使密码泄露也需要第二重验证。"),

                Map.of("id", "doc-file-upload", "source", "安全运维手册", "content",
                        "# 文件上传漏洞防护\n\n" +
                        "## 概述\n\n" +
                        "文件上传漏洞是指应用程序允许用户上传文件，但未对文件进行充分的安全验证，" +
                        "导致攻击者可以上传恶意文件（如WebShell）并执行。\n\n" +
                        "## 攻击方式\n\n" +
                        "- 上传WebShell（如PHP、JSP木马）\n" +
                        "- 上传恶意脚本文件\n" +
                        "- 利用文件解析漏洞\n\n" +
                        "## 防护方案\n\n" +
                        "### 1. 文件类型白名单\n\n" +
                        "只允许上传指定类型的文件（如jpg、png、pdf），不要使用黑名单策略。\n\n" +
                        "### 2. 文件头检查\n\n" +
                        "检查文件的Magic Number（文件头），确认文件真实类型与扩展名一致。\n\n" +
                        "### 3. 上传目录配置\n\n" +
                        "将上传目录设置为不可执行脚本，禁止上传目录的执行权限。\n\n" +
                        "### 4. 文件重命名\n\n" +
                        "上传后对文件进行重命名，使用随机名称，防止文件名注入。"),

                Map.of("id", "doc-waf-rules", "source", "安全设备手册", "content",
                        "# WAF规则配置指南\n\n" +
                        "## 概述\n\n" +
                        "Web应用防火墙（WAF）是保护Web应用安全的重要设备。" +
                        "通过配置合理的规则，WAF可以检测和阻止常见的Web攻击。\n\n" +
                        "## SQL注入规则\n\n" +
                        "检测SQL注入的关键特征：\n" +
                        "- UNION SELECT\n" +
                        "- OR 1=1\n" +
                        "- 单引号闭合\n" +
                        "- 注释符（--、#、/*）\n\n" +
                        "## XSS规则\n\n" +
                        "检测XSS攻击的关键特征：\n" +
                        "- <script>标签\n" +
                        "- javascript:协议\n" +
                        "- 事件处理器（onclick、onerror等）\n" +
                        "- eval()函数\n\n" +
                        "## 规则调优\n\n" +
                        "WAF规则需要定期调优，平衡安全性和误报率：\n" +
                        "- 监控误报日志\n" +
                        "- 调整规则阈值\n" +
                        "- 添加白名单例外\n" +
                        "- 定期更新规则库"),

                Map.of("id", "doc-ids-ips", "source", "安全设备手册", "content",
                        "# IDS/IPS使用指南\n\n" +
                        "## 概述\n\n" +
                        "入侵检测系统（IDS）和入侵防御系统（IPS）是网络安全的重要组成部分。" +
                        "IDS负责监控和告警，IPS在此基础上还能主动阻断攻击。\n\n" +
                        "## IDS工作原理\n\n" +
                        "IDS通过分析网络流量或系统日志来识别可疑活动：\n" +
                        "- 基于签名的检测：匹配已知攻击特征\n" +
                        "- 基于异常的检测：识别偏离正常行为的活动\n\n" +
                        "## 部署建议\n\n" +
                        "### 1. 网络位置\n\n" +
                        "IDS应部署在关键网络节点，如DMZ边界、核心交换机旁路。\n\n" +
                        "### 2. 规则更新\n\n" +
                        "定期更新检测规则库，确保能识别最新的攻击方式。\n\n" +
                        "### 3. 告警处理\n\n" +
                        "建立告警处理流程，对IDS告警进行分类和响应。"),

                Map.of("id", "doc-log-analysis", "source", "安全运维手册", "content",
                        "# 安全日志分析\n\n" +
                        "## 概述\n\n" +
                        "安全日志分析是安全运营的核心工作之一。通过分析系统日志，" +
                        "可以及时发现安全事件、识别攻击行为、追溯攻击路径。\n\n" +
                        "## 关注的日志类型\n\n" +
                        "### 1. 认证日志\n\n" +
                        "关注异常登录行为：非工作时间登录、异地登录、多次失败后成功。\n\n" +
                        "### 2. 权限变更日志\n\n" +
                        "关注权限提升、角色变更、敏感操作授权等事件。\n\n" +
                        "### 3. 文件访问日志\n\n" +
                        "关注敏感文件的访问、修改、删除操作，特别是系统配置文件。\n\n" +
                        "## 分析方法\n\n" +
                        "### 关联分析\n\n" +
                        "将多个日志源的数据进行关联分析，识别复杂的攻击链。\n\n" +
                        "### 基线对比\n\n" +
                        "建立正常行为基线，当实际行为偏离基线时触发告警。"),

                Map.of("id", "doc-network-segmentation", "source", "安全架构指南", "content",
                        "# 网络分段隔离\n\n" +
                        "## 概述\n\n" +
                        "网络分段是将网络划分为多个独立区域的安全措施。" +
                        "通过网络分段，可以限制攻击者的横向移动，即使一个区域被攻破，也不会影响其他区域。\n\n" +
                        "## 分段策略\n\n" +
                        "### 1. DMZ区域\n\n" +
                        "放置对外提供服务的服务器（Web服务器、邮件服务器），" +
                        "与内部网络通过防火墙隔离。\n\n" +
                        "### 2. 内部办公区\n\n" +
                        "员工办公网络，与服务器区域隔离，限制对服务器的直接访问。\n\n" +
                        "### 3. 核心数据区\n\n" +
                        "数据库、文件服务器等核心数据资产，实施最严格的访问控制。\n\n" +
                        "## 实施要点\n\n" +
                        "- 使用VLAN进行逻辑隔离\n" +
                        "- 配置防火墙策略，只开放必要的端口\n" +
                        "- 实施最小权限原则，限制跨区域访问\n" +
                        "- 监控跨区域流量，识别异常访问"),

                Map.of("id", "doc-incident-response", "source", "应急响应手册", "content",
                        "# 安全事件响应流程\n\n" +
                        "## 概述\n\n" +
                        "安全事件响应是组织在遭遇安全事件时的标准化处理流程。" +
                        "一个完善的响应流程可以最大限度地减少安全事件的影响。\n\n" +
                        "## 响应阶段\n\n" +
                        "### 1. 检测与识别\n\n" +
                        "通过监控系统、IDS告警、用户报告等渠道发现安全事件，" +
                        "确认事件的真实性和严重程度。\n\n" +
                        "### 2. 遏制\n\n" +
                        "立即采取措施限制事件的影响范围：\n" +
                        "- 隔离受感染的系统\n" +
                        "- 封禁攻击者IP\n" +
                        "- 禁用被利用的账户\n\n" +
                        "### 3. 根除\n\n" +
                        "彻底清除攻击者留下的后门、恶意软件，修复被利用的漏洞。\n\n" +
                        "### 4. 恢复\n\n" +
                        "将受影响的系统恢复到正常状态，从备份恢复数据，验证系统安全。\n\n" +
                        "### 5. 总结\n\n" +
                        "撰写事件报告，分析攻击原因和过程，总结经验教训，改进安全措施。")
        );
    }
}
