package com.example.aidemo.model;

/**
 * AI分析结果：结构化JSON输出
 * 
 * 学习要点：
 * - 对应大模型返回的JSON格式
 * - severity: 告警严重级别 (high/medium/low)
 * - type: 攻击类型
 * - summary: 一句话摘要
 * - suggestion: 处置建议
 */
public class AlertAnalysisResponse {

    private String severity;
    private String type;
    private String summary;
    private String suggestion;
    private String model;      // 用了哪个模型
    private long latencyMs;    // 调用耗时(毫秒)

    public AlertAnalysisResponse() {}

    // Getters & Setters
    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public String getSuggestion() { return suggestion; }
    public void setSuggestion(String suggestion) { this.suggestion = suggestion; }

    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }

    public long getLatencyMs() { return latencyMs; }
    public void setLatencyMs(long latencyMs) { this.latencyMs = latencyMs; }
}
