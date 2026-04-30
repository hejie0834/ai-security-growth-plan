package com.example.aidemo.model;

/**
 * 用户请求：发送一条安全告警让AI分析
 */
public class AlertAnalysisRequest {

    /**
     * 告警原始内容，比如一条SQL注入日志
     */
    private String alertContent;

    public AlertAnalysisRequest() {}

    public AlertAnalysisRequest(String alertContent) {
        this.alertContent = alertContent;
    }

    public String getAlertContent() { return alertContent; }
    public void setAlertContent(String alertContent) { this.alertContent = alertContent; }
}
