package com.example.alertsummarizer.controller;

import com.example.alertsummarizer.service.EvaluationService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 效果评估接口
 * 
 * 提供以下接口：
 * 1. GET  /api/evaluation/report     - 生成效果评估报告
 * 2. POST /api/evaluation/annotate   - 人工标注告警正确性
 * 
 * 学习点：
 * - AI工具必须有评估机制，不能"上线就完事"
 * - 评估维度：准确率、延迟、成本、成功率
 * - 人工抽检是评估准确率的最终手段
 */
@RestController
@RequestMapping("/api/evaluation")
public class EvaluationController {

    private final EvaluationService evaluationService;

    public EvaluationController(EvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    /**
     * 生成效果评估报告
     * GET /api/evaluation/report
     * 
     * 返回：
     * {
     *   "count_stats": {"total": 10, "severity_distribution": {"high": 5, "medium": 3, "low": 2}},
     *   "latency_stats": {"avg_ms": 3200, "max_ms": 8500, "min_ms": 1200},
     *   "cost_stats": {"total_tokens": 15000, "avg_tokens_per_alert": 1500, "estimated_cost_yuan": "0.0225"},
     *   "quality_stats": {"success_count": 9, "error_count": 1, "success_rate": "90.0%"}
     * }
     */
    @GetMapping("/report")
    public Map<String, Object> report() {
        return evaluationService.generateReport();
    }

    /**
     * 人工标注告警正确性
     * POST /api/evaluation/annotate
     * {"alert_id": 1, "correct": true, "correct_severity": "high"}
     */
    @PostMapping("/annotate")
    public Map<String, Object> annotate(@RequestBody Map<String, Object> request) {
        Long alertId = Long.valueOf(request.get("alert_id").toString());
        Boolean correct = (Boolean) request.get("correct");
        String correctSeverity = (String) request.getOrDefault("correct_severity", "");
        return evaluationService.annotate(alertId, correct, correctSeverity);
    }
}
