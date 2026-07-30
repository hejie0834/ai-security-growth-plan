package com.example.dedup.controller;

import com.example.dedup.model.PipelineResult;
import com.example.dedup.model.SecurityAlert;
import com.example.dedup.service.AlertPipeline;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 批量告警处理接口
 *
 * POST /api/alerts/batch — 批量处理告警，返回每条的去重结果和汇总统计
 */
@RestController
@RequestMapping("/api/alerts")
public class BatchController {

    private final AlertPipeline pipeline;

    public BatchController(AlertPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @PostMapping("/batch")
    public Map<String, Object> processBatch(@RequestBody List<SecurityAlert> alerts) {
        List<PipelineResult> results = new ArrayList<>();
        int exactDup = 0, fuzzyDup = 0, accepted = 0;

        for (SecurityAlert alert : alerts) {
            PipelineResult result = pipeline.process(alert);
            results.add(result);
            switch (result.getStatus()) {
                case "EXACT_DUPLICATE" -> exactDup++;
                case "FUZZY_DUPLICATE" -> fuzzyDup++;
                case "ACCEPTED" -> accepted++;
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("total", alerts.size());
        summary.put("exactDuplicate", exactDup);
        summary.put("fuzzyDuplicate", fuzzyDup);
        summary.put("accepted", accepted);
        double dedupRate = alerts.size() > 0
            ? (double)(exactDup + fuzzyDup) / alerts.size() * 100 : 0;
        summary.put("dedupRate", String.format("%.1f%%", dedupRate));
        summary.put("details", results);
        return summary;
    }
}
