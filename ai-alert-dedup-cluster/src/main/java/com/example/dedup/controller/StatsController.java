package com.example.dedup.controller;

import com.example.dedup.service.AlertPipeline;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 去重统计接口
 *
 * GET /api/stats — 查看去重统计数据
 */
@RestController
@RequestMapping("/api")
public class StatsController {

    private final AlertPipeline pipeline;

    public StatsController(AlertPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @GetMapping("/stats")
    public Map<String, Object> getStats() {
        return pipeline.getStats();
    }
}
