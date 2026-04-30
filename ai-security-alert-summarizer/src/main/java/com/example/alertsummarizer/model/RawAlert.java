package com.example.alertsummarizer.model;

/**
 * 原始告警模型
 * 
 * 学习点：这是从Kafka消费到的告警数据结构
 * - 用JSON格式在Kafka中传输
 * - 包含告警的基本信息（来源、内容、时间）
 */
public class RawAlert {
    private String id;
    private String source;       // 告警来源：WAF, IDS, HIDS, Firewall
    private String content;      // 告警原始内容
    private String timestamp;    // 告警时间
    private String sourceIp;     // 来源IP（可选）
    private String targetPath;   // 目标路径（可选）

    public RawAlert() {}

    public RawAlert(String id, String source, String content, String timestamp) {
        this.id = id;
        this.source = source;
        this.content = content;
        this.timestamp = timestamp;
    }

    // Getters & Setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getTimestamp() { return timestamp; }
    public void setTimestamp(String timestamp) { this.timestamp = timestamp; }
    public String getSourceIp() { return sourceIp; }
    public void setSourceIp(String sourceIp) { this.sourceIp = sourceIp; }
    public String getTargetPath() { return targetPath; }
    public void setTargetPath(String targetPath) { this.targetPath = targetPath; }
}
