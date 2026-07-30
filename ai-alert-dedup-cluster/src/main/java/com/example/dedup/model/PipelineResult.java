package com.example.dedup.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PipelineResult {

    private String status;
    private String message;
    private SecurityAlert alert;

    public static PipelineResult duplicate(String reason, SecurityAlert alert) {
        return PipelineResult.builder()
                .status("DUPLICATE")
                .message(reason)
                .alert(alert)
                .build();
    }

    public static PipelineResult accepted(SecurityAlert alert) {
        return PipelineResult.builder()
                .status("ACCEPTED")
                .message("告警已接受，等待聚类分析")
                .alert(alert)
                .build();
    }
}
