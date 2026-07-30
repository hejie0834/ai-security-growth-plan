package com.example.dedup.service;

import com.example.dedup.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

/**
 * 告警处理流水线
 *
 * 流程：原始告警 → 精确去重 → 模糊去重 → 缓冲区 → 定时聚类
 */
@Service
@EnableScheduling
public class AlertPipeline {

    private static final Logger log = LoggerFactory.getLogger(AlertPipeline.class);

    private final ExactDedupService exactDedup;
    private final FuzzyDedupService fuzzyDedup;
    private final ClusterService clusterService;
    private final StringRedisTemplate redisTemplate;

    private final List<SecurityAlert> buffer = Collections.synchronizedList(new ArrayList<>());

    private final LongAdder totalReceived = new LongAdder();
    private final LongAdder exactDedupCount = new LongAdder();
    private final LongAdder fuzzyDedupCount = new LongAdder();
    private final LongAdder acceptedCount = new LongAdder();
    private final AtomicInteger clusterRounds = new AtomicInteger(0);

    public AlertPipeline(ExactDedupService exactDedup,
                         FuzzyDedupService fuzzyDedup,
                         ClusterService clusterService,
                         StringRedisTemplate redisTemplate) {
        this.exactDedup = exactDedup;
        this.fuzzyDedup = fuzzyDedup;
        this.clusterService = clusterService;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 处理一条原始告警
     */
    public PipelineResult process(SecurityAlert alert) {
        totalReceived.increment();

        // 第1层：精确去重
        DedupResult exactResult = exactDedup.check(alert);
        if (exactResult == DedupResult.DUPLICATE) {
            exactDedupCount.increment();
            return PipelineResult.duplicate("精确重复告警", alert);
        }

        // 第2层：模糊去重
        Optional<DedupMatch> fuzzyResult = fuzzyDedup.fuzzyDedup(alert);
        if (fuzzyResult.isPresent()) {
            fuzzyDedupCount.increment();
            double score = fuzzyResult.get().getScore();
            return PipelineResult.duplicate(
                "语义相似，相似度: " + String.format("%.2f", score), alert);
        }

        // 通过去重，加入缓冲区
        buffer.add(alert);
        acceptedCount.increment();
        return PipelineResult.accepted(alert);
    }

    /**
     * 定时任务：每10分钟对缓冲区中的告警进行聚类
     */
    @Scheduled(fixedRateString = "${dedup.cluster-interval-ms:600000}")
    public void scheduledClustering() {
        if (buffer.isEmpty()) return;

        List<SecurityAlert> toProcess;
        synchronized (buffer) {
            if (buffer.isEmpty()) return;
            toProcess = new ArrayList<>(buffer);
            buffer.clear();
        }

        log.info("开始第{}轮聚类，待处理告警: {}条", clusterRounds.incrementAndGet(), toProcess.size());

        long start = System.currentTimeMillis();
        List<AlertCluster> clusters = clusterService.clusterAlerts(toProcess);
        long elapsed = System.currentTimeMillis() - start;

        log.info("聚类完成，耗时: {}ms，生成{}个聚类", elapsed, clusters.size());

        for (AlertCluster cluster : clusters) {
            log.info("  聚类: {} | 级别: {} | 告警数: {} | 摘要: {}",
                cluster.getName(), cluster.getSeverity(),
                cluster.getAlerts().size(), cluster.getSummary());
        }
    }

    /**
     * 获取去重统计信息
     */
    public Map<String, Object> getStats() {
        long total = totalReceived.sum();
        long exact = exactDedupCount.sum();
        long fuzzy = fuzzyDedupCount.sum();
        long accepted = acceptedCount.sum();
        double dedupRate = total > 0 ? (double)(exact + fuzzy) / total * 100 : 0;

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalReceived", total);
        stats.put("exactDedupCount", exact);
        stats.put("fuzzyDedupCount", fuzzy);
        stats.put("acceptedCount", accepted);
        stats.put("dedupRate", String.format("%.1f%%", dedupRate));
        stats.put("clusterRounds", clusterRounds.get());
        stats.put("bufferSize", buffer.size());
        return stats;
    }
}
