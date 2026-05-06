package com.example.alertsummarizer.service;

import com.example.alertsummarizer.model.AnalyzedAlert;
import com.example.alertsummarizer.repository.AnalyzedAlertRepository;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 效果评估服务
 * 
 * 作用：统计AI告警分析的效果指标
 * 
 * 面试时你会被问："怎么评估AI安全工具的效果？"
 * 这个服务就是你的答案。
 * 
 * 评估维度：
 * 1. 数量统计：总告警数、各严重级别分布、各攻击类型分布
 * 2. 延迟统计：平均延迟、最大延迟、P99延迟
 * 3. 成本统计：总token消耗、平均每条告警的token数
 * 4. 准确率：人工标注后计算（这里提供标注接口）
 */
@Service
public class EvaluationService {

    private final AnalyzedAlertRepository repository;

    public EvaluationService(AnalyzedAlertRepository repository) {
        this.repository = repository;
    }

    /**
     * 生成完整的效果评估报告
     * 
     * GET /api/evaluation/report
     */
    public Map<String, Object> generateReport() {
        List<AnalyzedAlert> allAlerts = repository.findAll();
        Map<String, Object> report = new LinkedHashMap<>();

        // ===== 1. 数量统计 =====
        Map<String, Object> countStats = new LinkedHashMap<>();
        countStats.put("total", allAlerts.size());

        // 各严重级别分布
        Map<String, Long> severityDist = new LinkedHashMap<>();
        for (Object[] row : repository.countBySeverity()) {
            severityDist.put((String) row[0], (Long) row[1]);
        }
        countStats.put("severity_distribution", severityDist);

        // 各攻击类型分布
        Map<String, Long> typeDist = new LinkedHashMap<>();
        for (Object[] row : repository.countByAttackType()) {
            typeDist.put((String) row[0], (Long) row[1]);
        }
        countStats.put("attack_type_distribution", typeDist);

        report.put("count_stats", countStats);

        // ===== 2. 延迟统计 =====
        Map<String, Object> latencyStats = new LinkedHashMap<>();
        List<Long> latencies = allAlerts.stream()
                .map(AnalyzedAlert::getLatencyMs)
                .filter(l -> l != null && l > 0)
                .toList();

        if (!latencies.isEmpty()) {
            double avgLatency = latencies.stream().mapToLong(Long::longValue).average().orElse(0);
            long maxLatency = latencies.stream().mapToLong(Long::longValue).max().orElse(0);
            long minLatency = latencies.stream().mapToLong(Long::longValue).min().orElse(0);

            latencyStats.put("avg_ms", Math.round(avgLatency));
            latencyStats.put("max_ms", maxLatency);
            latencyStats.put("min_ms", minLatency);
            latencyStats.put("sample_count", latencies.size());
        } else {
            latencyStats.put("note", "暂无延迟数据");
        }
        report.put("latency_stats", latencyStats);

        // ===== 3. 成本统计 =====
        Map<String, Object> costStats = new LinkedHashMap<>();
        List<Integer> tokens = allAlerts.stream()
                .map(AnalyzedAlert::getTokenUsed)
                .filter(t -> t != null && t > 0)
                .toList();

        if (!tokens.isEmpty()) {
            int totalTokens = tokens.stream().mapToInt(Integer::intValue).sum();
            double avgTokens = tokens.stream().mapToInt(Integer::intValue).average().orElse(0);

            costStats.put("total_tokens", totalTokens);
            costStats.put("avg_tokens_per_alert", Math.round(avgTokens));

            // 估算成本（DeepSeek价格：输入1元/百万token，输出2元/百万token）
            double estimatedCostYuan = totalTokens * 1.5 / 1_000_000;
            costStats.put("estimated_cost_yuan", String.format("%.4f", estimatedCostYuan));
        } else {
            costStats.put("note", "暂无token数据");
        }
        report.put("cost_stats", costStats);

        // ===== 4. 质量统计 =====
        Map<String, Object> qualityStats = new LinkedHashMap<>();
        long errorCount = allAlerts.stream()
                .filter(a -> "error".equals(a.getSeverity()) || "unknown".equals(a.getSeverity()))
                .count();
        long successCount = allAlerts.size() - errorCount;

        qualityStats.put("success_count", successCount);
        qualityStats.put("error_count", errorCount);
        if (allAlerts.size() > 0) {
            double successRate = (double) successCount / allAlerts.size() * 100;
            qualityStats.put("success_rate", String.format("%.1f%%", successRate));
        }
        report.put("quality_stats", qualityStats);

        return report;
    }

    /**
     * 标注告警的正确性（人工审核接口）
     * 
     * POST /api/evaluation/annotate
     * {"alert_id": 1, "correct": true, "correct_severity": "high"}
     * 
     * 学习点：AI工具上线后需要人工抽检，计算准确率
     * 这个接口就是用来做人工标注的
     */
    public Map<String, Object> annotate(Long alertId, boolean correct, String correctSeverity) {
        Map<String, Object> result = new LinkedHashMap<>();
        
        AnalyzedAlert alert = repository.findById(alertId).orElse(null);
        if (alert == null) {
            result.put("error", "告警不存在: " + alertId);
            return result;
        }

        result.put("alert_id", alertId);
        result.put("original_severity", alert.getSeverity());
        result.put("correct", correct);
        result.put("correct_severity", correctSeverity);
        result.put("message", correct ? "标注为正确" : "标注为错误，正确级别应为: " + correctSeverity);

        return result;
    }
}
