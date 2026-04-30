package com.example.alertsummarizer.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Kafka配置类
 * 
 * 学习点：
 * - @Bean 创建Topic，Spring Boot启动时自动创建
 * - raw-alerts: 原始告警输入Topic
 * - analyzed-alerts: 分析结果输出Topic
 */
@Configuration
public class KafkaConfig {

    @Value("${alert.kafka.input-topic:raw-alerts}")
    private String inputTopic;

    @Value("${alert.kafka.output-topic:analyzed-alerts}")
    private String outputTopic;

    @Bean
    public NewTopic rawAlertsTopic() {
        return new NewTopic(inputTopic, 3, (short) 1);  // 3个分区，1个副本
    }

    @Bean
    public NewTopic analyzedAlertsTopic() {
        return new NewTopic(outputTopic, 3, (short) 1);
    }
}
