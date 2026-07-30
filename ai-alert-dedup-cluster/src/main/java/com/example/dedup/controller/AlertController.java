package com.example.dedup.controller;

import com.example.dedup.model.PipelineResult;
import com.example.dedup.model.SecurityAlert;
import com.example.dedup.service.AlertPipeline;
import org.springframework.web.bind.annotation.*;

/**
 * 告警处理接口
 *
 * POST /api/alerts/process — 处理单条告警
 */
@RestController
@RequestMapping("/api/alerts")
public class AlertController {

    private final AlertPipeline pipeline;

    public AlertController(AlertPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @PostMapping("/process")
    public PipelineResult processAlert(@RequestBody SecurityAlert alert) {
        return pipeline.process(alert);
    }
}
