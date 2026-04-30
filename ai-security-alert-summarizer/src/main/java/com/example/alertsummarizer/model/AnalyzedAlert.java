package com.example.alertsummarizer.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * 分析后的告警（JPA实体，存入数据库）
 * 
 * 学习点：
 * - @Entity 标记为JPA实体，自动映射到数据库表
 * - @Id + @GeneratedValue 自动主键
 * - 原始告警 + LLM分析结果 合并存储
 */
@Entity
@Table(name = "analyzed_alerts")
public class AnalyzedAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "alert_id")
    private String alertId;         // 原始告警ID

    @Column(name = "source")
    private String source;          // 告警来源

    @Column(name = "original_content", length = 2000)
    private String originalContent; // 原始告警内容

    // ===== LLM分析结果 =====
    @Column(name = "severity")
    private String severity;        // 严重级别：high/medium/low

    @Column(name = "attack_type")
    private String attackType;      // 攻击类型

    @Column(name = "summary", length = 1000)
    private String summary;         // AI生成的一句话摘要

    @Column(name = "suggestion", length = 2000)
    private String suggestion;      // AI生成的处置建议

    @Column(name = "model_used")
    private String modelUsed;       // 使用的模型

    @Column(name = "latency_ms")
    private Long latencyMs;         // 分析耗时

    @Column(name = "token_used")
    private Integer tokenUsed;      // 消耗的token数

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "source_ip")
    private String sourceIp;

    @Column(name = "target_path")
    private String targetPath;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    // Getters & Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getAlertId() { return alertId; }
    public void setAlertId(String alertId) { this.alertId = alertId; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getOriginalContent() { return originalContent; }
    public void setOriginalContent(String originalContent) { this.originalContent = originalContent; }
    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }
    public String getAttackType() { return attackType; }
    public void setAttackType(String attackType) { this.attackType = attackType; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getSuggestion() { return suggestion; }
    public void setSuggestion(String suggestion) { this.suggestion = suggestion; }
    public String getModelUsed() { return modelUsed; }
    public void setModelUsed(String modelUsed) { this.modelUsed = modelUsed; }
    public Long getLatencyMs() { return latencyMs; }
    public void setLatencyMs(Long latencyMs) { this.latencyMs = latencyMs; }
    public Integer getTokenUsed() { return tokenUsed; }
    public void setTokenUsed(Integer tokenUsed) { this.tokenUsed = tokenUsed; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public String getSourceIp() { return sourceIp; }
    public void setSourceIp(String sourceIp) { this.sourceIp = sourceIp; }
    public String getTargetPath() { return targetPath; }
    public void setTargetPath(String targetPath) { this.targetPath = targetPath; }
}
