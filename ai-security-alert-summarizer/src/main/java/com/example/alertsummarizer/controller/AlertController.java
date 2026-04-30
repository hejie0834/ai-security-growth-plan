package com.example.alertsummarizer.controller;

import com.example.alertsummarizer.model.AnalyzedAlert;
import com.example.alertsummarizer.model.RawAlert;
import com.example.alertsummarizer.producer.AlertProducer;
import com.example.alertsummarizer.repository.AnalyzedAlertRepository;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 告警查询接口
 * 
 * 提供以下接口：
 * 1. GET  /api/alerts              - 查询最近20条告警
 * 2. GET  /api/alerts/severity/{s} - 按严重级别查询
 * 3. GET  /api/alerts/stats        - 统计各类型告警数量
 * 4. POST /api/alerts/send         - 手动发送一条告警到Kafka
 * 5. POST /api/alerts/send-batch   - 批量发送模拟告警
 */
@RestController
@RequestMapping("/api/alerts")
public class AlertController {

    private final AnalyzedAlertRepository repository;
    private final AlertProducer producer;

    public AlertController(AnalyzedAlertRepository repository, AlertProducer producer) {
        this.repository = repository;
        this.producer = producer;
    }

    /**
     * 查询最近20条告警
     * GET /api/alerts
     */
    @GetMapping
    public List<AnalyzedAlert> listRecent() {
        return repository.findTop20ByOrderByCreatedAtDesc();
    }

    /**
     * 按严重级别查询
     * GET /api/alerts/severity/high
     */
    @GetMapping("/severity/{severity}")
    public List<AnalyzedAlert> listBySeverity(@PathVariable String severity) {
        return repository.findBySeverityOrderByCreatedAtDesc(severity);
    }

    /**
     * 统计各严重级别和攻击类型的数量
     * GET /api/alerts/stats
     */
    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> stats = new LinkedHashMap<>();

        Map<String, Long> severityCount = new LinkedHashMap<>();
        for (Object[] row : repository.countBySeverity()) {
            severityCount.put((String) row[0], (Long) row[1]);
        }
        stats.put("severity", severityCount);

        Map<String, Long> typeCount = new LinkedHashMap<>();
        for (Object[] row : repository.countByAttackType()) {
            typeCount.put((String) row[0], (Long) row[1]);
        }
        stats.put("attack_type", typeCount);
        stats.put("total", repository.count());

        return stats;
    }

    /**
     * 手动发送一条告警到Kafka
     * POST /api/alerts/send
     * {"source":"WAF","content":"SQL Injection detected..."}
     */
    @PostMapping("/send")
    public Map<String, Object> sendAlert(@RequestBody Map<String, String> request) {
        RawAlert alert = new RawAlert();
        alert.setId("manual-" + System.currentTimeMillis());
        alert.setSource(request.getOrDefault("source", "Manual"));
        alert.setContent(request.getOrDefault("content", ""));
        alert.setTimestamp(java.time.LocalDateTime.now().toString());
        producer.sendAlert(alert);
        return Map.of("status", "sent", "id", alert.getId());
    }

    /**
     * 批量发送模拟告警
     * POST /api/alerts/send-batch?count=5
     */
    @PostMapping("/send-batch")
    public Map<String, Object> sendBatch(@RequestParam(defaultValue = "5") int count) {
        int sent = producer.sendBatchAlerts(count);
        return Map.of("status", "sent", "count", sent);
    }

    /**
     * 健康检查
     */
    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("status", "ok");
        info.put("total_alerts", repository.count());
        info.put("service", "ai-security-alert-summarizer");
        return info;
    }
}
