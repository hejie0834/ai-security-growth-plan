package com.example.aidemo.guard;

import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * 安全关键词检查器 —— 请求守卫第1层
 *
 * 作用：用字符串匹配快速判断用户输入是否可能与安全相关
 *
 * 优点：
 * - 速度快（微秒级，不调API）
 * - 免费（不消耗token）
 * - 简单可靠
 *
 * 缺点：
 * - 可能误判（比如"我的密码是鱼香肉丝"会因为包含"密码"而放行）
 * - 可能漏判（比如"怎么黑进服务器"没有安全关键词但确实是安全问题）
 *
 * 所以它只是第1层过滤，后面还有AI意图分类做第2层兜底。
 */
@Service
public class SecurityKeywordChecker {

    /**
     * 安全相关关键词集合
     *
     * 分类：
     * 1. 攻击类型：sql注入、xss、csrf等
     * 2. 安全工具：waf、ids、siem等
     * 3. 安全概念：漏洞、威胁、渗透等
     * 4. 英文关键词：vulnerability、exploit等
     */
    private static final Set<String> SECURITY_KEYWORDS = Set.of(
            // === 攻击类型 ===
            "漏洞", "攻击", "注入", "xss", "csrf", "ssrf", "rce", "lfi", "rfi",
            "sql注入", "命令注入", "文件包含", "目录遍历", "文件上传",
            "暴力破解", "字典攻击", "撞库", "脱库", "拖库",
            "钓鱼", "社工", "供应链攻击", "零日", "0day",
            "提权", "横向移动", "后门", "反弹shell", "权限维持",

            // === 安全工具/系统 ===
            "waf", "ids", "ips", "防火墙", "siem", "soc", "edr", "xdr",
            "蜜罐", "沙箱", "扫描器", "漏扫",

            // === 安全概念 ===
            "恶意", "木马", "病毒", "蠕虫", "勒索", "挖矿",
            "威胁", "情报", "ioc", "apt", "漏洞利用",
            "渗透", "红队", "蓝队", "紫队",
            "加密", "解密", "认证", "授权", "token", "session", "cookie",
            "日志", "告警", "安全运营", "应急响应", "溯源",
            "基线", "加固", "合规", "审计",

            // === 漏洞编号 ===
            "cve", "cnvd", "cnnvd", "poc", "payload", "exp",

            // === 英文关键词 ===
            "vulnerability", "exploit", "malware", "attack", "injection",
            "security", "firewall", "intrusion", "threat", "phishing",
            "ransomware", "trojan", "botnet", "ddos", "dos",
            "authentication", "authorization", "encryption",
            "penetration", "pentest", "forensic"
    );

    /**
     * 检查输入是否可能与安全相关
     *
     * 算法：遍历所有关键词，只要命中一个就认为"可能是安全相关"
     * 这是一个宽松的策略，宁可放过（让AI第2层判断），不要误杀
     *
     * @param input 用户输入
     * @return true=可能是安全相关（放行到第2层），false=明显非安全（直接拒绝）
     */
    public boolean mightBeSecurity(String input) {
        if (input == null || input.isBlank()) return false;

        String lowerInput = input.toLowerCase();

        return SECURITY_KEYWORDS.stream()
                .anyMatch(keyword -> lowerInput.contains(keyword.toLowerCase()));
    }

    /**
     * 获取命中的关键词（用于日志和调试）
     */
    public java.util.List<String> getMatchedKeywords(String input) {
        if (input == null || input.isBlank()) return java.util.List.of();

        String lowerInput = input.toLowerCase();

        return SECURITY_KEYWORDS.stream()
                .filter(keyword -> lowerInput.contains(keyword.toLowerCase()))
                .toList();
    }
}
