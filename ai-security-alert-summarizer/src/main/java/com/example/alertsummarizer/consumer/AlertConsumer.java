package com.example.alertsummarizer.consumer;

import com.example.alertsummarizer.model.AnalyzedAlert;
import com.example.alertsummarizer.model.RawAlert;
import com.example.alertsummarizer.repository.AnalyzedAlertRepository;
import com.example.alertsummarizer.service.LlmService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 告警消费者 - 从Kafka读取原始告警，调用LLM分析，存储结果
 * 
 * 学习要点：
 * 1. @KafkaListener 监听指定Topic，收到消息自动触发方法
 * 2. 消费流程：读取告警 → 调用LLM → 存储结果 → 发送到输出Topic
 * 3. 这是整个项目的核心服务！
 * 
 * 数据流：
 * Kafka(raw-alerts) → 消费者 → LLM分析 → 存DB + 发到Kafka(analyzed-alerts)
 */
@Service
public class AlertConsumer {

    private static final Logger log = LoggerFactory.getLogger(AlertConsumer.class);
    private final LlmService llmService;
    private final AnalyzedAlertRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public AlertConsumer(LlmService llmService, AnalyzedAlertRepository repository,
                         KafkaTemplate<String, String> kafkaTemplate) {
        this.llmService = llmService;
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = new ObjectMapper();
    }

    /**
     * 监听raw-alerts Topic，消费告警消息
     * 
     * 学习点：
     * - @KafkaListener(topics = "raw-alerts") 监听指定Topic
     * - groupId 对应application.yml中的group-id
     * - 每收到一条消息，这个方法就被调用一次
     * - 参数 message 是Kafka消息的value部分（JSON字符串）
     */
    @KafkaListener(topics = "${alert.kafka.input-topic:raw-alerts}", groupId = "alert-summarizer-group")
    public void consumeAlert(String message) {
        log.info("收到Kafka消息，长度: {}", message.length());

        try {
            // 1. 反序列化：JSON字符串 → RawAlert对象
            RawAlert rawAlert = objectMapper.readValue(message, RawAlert.class);
            log.info("解析告警: id={}, source={}", rawAlert.getId(), rawAlert.getSource());

            // 2. 调用LLM分析告警
            Map<String, Object> analysis = llmService.analyzeAlert(rawAlert.getContent());

            // 3. 构建分析结果
            AnalyzedAlert analyzed = new AnalyzedAlert();
            analyzed.setAlertId(rawAlert.getId());
            analyzed.setSource(rawAlert.getSource());
            analyzed.setOriginalContent(rawAlert.getContent());
            analyzed.setSourceIp(rawAlert.getSourceIp());
            analyzed.setTargetPath(rawAlert.getTargetPath());
            analyzed.setSeverity((String) analysis.getOrDefault("severity", "unknown"));
            analyzed.setAttackType((String) analysis.getOrDefault("attack_type", "unknown"));
            analyzed.setSummary((String) analysis.getOrDefault("summary", ""));
            analyzed.setSuggestion((String) analysis.getOrDefault("suggestion", ""));
            analyzed.setModelUsed((String) analysis.getOrDefault("model_used", ""));
            analyzed.setLatencyMs((Long) analysis.getOrDefault("latency_ms", 0L));
            analyzed.setTokenUsed((Integer) analysis.getOrDefault("token_used", 0));

            // 4. 存入数据库
            AnalyzedAlert saved = repository.save(analyzed);
            log.info("告警分析结果已存入数据库: id={}, severity={}, type={}",
                    saved.getAlertId(), saved.getSeverity(), saved.getAttackType());

            // 5. 发送到输出Topic（供下游系统消费）
            String outputJson = objectMapper.writeValueAsString(Map.of(
                    "alert_id", saved.getAlertId(),
                    "severity", saved.getSeverity(),
                    "attack_type", saved.getAttackType(),
                    "summary", saved.getSummary(),
                    "suggestion", saved.getSuggestion()
            ));
            kafkaTemplate.send("analyzed-alerts", saved.getAlertId(), outputJson);
            log.info("分析结果已发送到analyzed-alerts Topic");

        } catch (Exception e) {
            log.error("告警处理失败: {}", message, e);
        }
    }
}
