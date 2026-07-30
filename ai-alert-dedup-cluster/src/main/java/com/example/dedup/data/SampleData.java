package com.example.dedup.data;

import com.example.dedup.model.SecurityAlert;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 测试数据：4种去重场景
 *
 * 场景1：完全重复（精确去重应该捕获）
 *   同一SQL注入告警触发10次 → 只保留1条
 *
 * 场景2：语义相似（模糊去重应该捕获）
 *   措辞不同但都是SQL注入 → 只保留1条
 *
 * 场景3：相关攻击（聚类应该归为一组）
 *   同一IP的端口扫描+SSH暴力破解 → 归为一组
 *
 * 场景4：不相关告警（各自独立）
 *   SQL注入、端口扫描、XSS → 各自独立
 */
@Component
public class SampleData {

    public List<SecurityAlert> getAllSampleAlerts() {
        List<SecurityAlert> alerts = new ArrayList<>();
        alerts.addAll(getExactDuplicateAlerts());
        alerts.addAll(getFuzzyDuplicateAlerts());
        alerts.addAll(getRelatedAttackAlerts());
        alerts.addAll(getUnrelatedAlerts());
        return alerts;
    }

    /**
     * 场景1：完全重复（10条相同告警）
     */
    public List<SecurityAlert> getExactDuplicateAlerts() {
        List<SecurityAlert> alerts = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            alerts.add(SecurityAlert.builder()
                .id("ext-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("192.168.1.100")
                .attackType("SQL注入")
                .targetPath("/api/user")
                .targetPort(80)
                .content("GET /api/user?id=1\' OR 1=1 --")
                .timestamp(LocalDateTime.now().plusSeconds(i))
                .build());
        }
        return alerts;
    }

    /**
     * 场景2：语义相似（3条措辞不同的SQL注入）
     */
    public List<SecurityAlert> getFuzzyDuplicateAlerts() {
        return List.of(
            SecurityAlert.builder()
                .id("fuz-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("10.0.0.50").attackType("SQL注入")
                .targetPath("/api/login").targetPort(443)
                .content("POST /api/login username=admin\' OR \'1\'=\'1 --")
                .timestamp(LocalDateTime.now()).build(),
            SecurityAlert.builder()
                .id("fuz-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("10.0.0.50").attackType("SQL注入")
                .targetPath("/api/login").targetPort(443)
                .content("POST /api/login username=admin\' OR 1=1 #")
                .timestamp(LocalDateTime.now().plusSeconds(2)).build(),
            SecurityAlert.builder()
                .id("fuz-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("10.0.0.50").attackType("SQL注入")
                .targetPath("/api/login").targetPort(443)
                .content("POST /api/login username=admin\' OR \'1\'=\'1\' /*")
                .timestamp(LocalDateTime.now().plusSeconds(4)).build()
        );
    }

    /**
     * 场景3：相关攻击（同一IP的端口扫描+暴力破解，4条）
     */
    public List<SecurityAlert> getRelatedAttackAlerts() {
        return List.of(
            SecurityAlert.builder()
                .id("rel-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("10.0.0.50").attackType("端口扫描")
                .targetPath("-").targetPort(22)
                .content("检测到来自10.0.0.50对10.0.0.1:22的端口扫描")
                .timestamp(LocalDateTime.now()).build(),
            SecurityAlert.builder()
                .id("rel-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("10.0.0.50").attackType("端口扫描")
                .targetPath("-").targetPort(80)
                .content("检测到来自10.0.0.50对10.0.0.1:80的端口扫描")
                .timestamp(LocalDateTime.now().plusMinutes(1)).build(),
            SecurityAlert.builder()
                .id("rel-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("10.0.0.50").attackType("端口扫描")
                .targetPath("-").targetPort(443)
                .content("检测到来自10.0.0.50对10.0.0.1:443的端口扫描")
                .timestamp(LocalDateTime.now().plusMinutes(2)).build(),
            SecurityAlert.builder()
                .id("rel-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("10.0.0.50").attackType("SSH暴力破解")
                .targetPath("-").targetPort(22)
                .content("检测到来自10.0.0.50对10.0.0.1:22的SSH暴力破解尝试，连续失败15次")
                .timestamp(LocalDateTime.now().plusMinutes(5)).build()
        );
    }

    /**
     * 场景4：不相关告警（3条，各自独立）
     */
    public List<SecurityAlert> getUnrelatedAlerts() {
        return List.of(
            SecurityAlert.builder()
                .id("unr-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("172.16.0.55").attackType("XSS")
                .targetPath("/api/comment").targetPort(443)
                .content("POST /api/comment content=<script>alert(1)</script>")
                .timestamp(LocalDateTime.now()).build(),
            SecurityAlert.builder()
                .id("unr-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("203.0.113.10").attackType("命令注入")
                .targetPath("/api/ping").targetPort(8080)
                .content("GET /api/ping?host=127.0.0.1;cat /etc/passwd")
                .timestamp(LocalDateTime.now().plusSeconds(5)).build(),
            SecurityAlert.builder()
                .id("unr-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceIp("198.51.100.20").attackType("目录遍历")
                .targetPath("/api/files").targetPort(443)
                .content("GET /api/files?path=../../../etc/shadow")
                .timestamp(LocalDateTime.now().plusSeconds(10)).build()
        );
    }
}
