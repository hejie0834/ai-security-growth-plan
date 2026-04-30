package com.example.alertsummarizer.producer;

import com.example.alertsummarizer.model.RawAlert;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 告警生产者 - 模拟安全设备发送告警到Kafka
 * 
 * 学习点：
 * 1. KafkaTemplate.send() 发送消息到指定Topic
 * 2. @Scheduled 定时任务，每隔一段时间自动发送模拟告警
 * 3. 实际场景中，这个Producer是WAF/IDS等安全设备的接入层
 * 
 * 模拟数据包含6种常见安全告警：
 * - SQL注入
 * - XSS攻击
 * - 暴力破解
 * - 端口扫描
 * - 文件篡改
 * - 命令注入
 */
@Service
public class AlertProducer {

    private static final Logger log = LoggerFactory.getLogger(AlertProducer.class);
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final AtomicInteger alertCounter = new AtomicInteger(0);
    private final Random random = new Random();

    // 模拟告警模板
    private static final List<String[]> ALERT_TEMPLATES = List.of(
            new String[]{"WAF", "2026-04-30 10:23:45 [WAF] SQL Injection detected from 192.168.1.100: GET /api/user?id=1\' OR \'1\'=\'1 -- HTTP/1.1 200"},
            new String[]{"WAF", "2026-04-30 11:05:12 [WAF] XSS Attack detected from 172.16.0.55: POST /api/comment body=<script>document.location=\'http://evil.com/steal\'</script>"},
            new String[]{"Firewall", "2026-04-30 12:30:00 [Firewall] Multiple failed SSH login attempts: 45 attempts from 203.0.113.50 to 10.0.0.1:22 in 5 minutes"},
            new String[]{"IDS", "2026-04-30 13:15:33 [IDS] Suspicious port scan detected: Source 10.0.0.50 scanning ports 22,80,443,3306,6379 on host 10.0.0.1"},
            new String[]{"HIDS", "2026-04-30 14:45:22 [HIDS] File integrity change detected: /etc/passwd modified by process /usr/bin/python3, user=www-data"},
            new String[]{"WAF", "2026-04-30 15:20:18 [WAF] Command Injection detected from 10.0.0.99: GET /api/ping?host=127.0.0.1;cat /etc/passwd"}
    );

    public AlertProducer(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = new ObjectMapper();
    }

    /**
     * 发送一条告警到Kafka
     */
    public void sendAlert(RawAlert alert) {
        try {
            String json = objectMapper.writeValueAsString(alert);
            kafkaTemplate.send("raw-alerts", alert.getId(), json)
                    .whenComplete((result, failure) -> {
                        if (failure == null) {
                            log.info("告警发送成功: id={}, topic={}, partition={}",
                                    alert.getId(),
                                    result.getRecordMetadata().topic(),
                                    result.getRecordMetadata().partition());
                        } else {
                            log.error("告警发送失败: id={}", alert.getId(), failure);
                        }
                    });
        } catch (Exception e) {
            log.error("告警序列化失败", e);
        }
    }

    /**
     * 定时发送模拟告警（每30秒一条）
     * 
     * 学习点：@Scheduled(fixedRate = 30000) 表示每隔30000毫秒执行一次
     * 实际场景中不需要定时器，告警是实时推送的
     */
    @Scheduled(fixedRate = 30000)
    public void sendRandomAlert() {
        String[] template = ALERT_TEMPLATES.get(random.nextInt(ALERT_TEMPLATES.size()));
        String id = "alert-" + String.format("%04d", alertCounter.incrementAndGet());

        RawAlert alert = new RawAlert(id, template[0], template[1],
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));

        log.info("发送模拟告警 #{}: source={}", alertCounter.get(), template[0]);
        sendAlert(alert);
    }

    /**
     * 批量发送模拟告警（用于测试）
     */
    public int sendBatchAlerts(int count) {
        int sent = 0;
        for (int i = 0; i < count; i++) {
            String[] template = ALERT_TEMPLATES.get(i % ALERT_TEMPLATES.size());
            String id = "alert-" + String.format("%04d", alertCounter.incrementAndGet());

            RawAlert alert = new RawAlert(id, template[0], template[1],
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
            sendAlert(alert);
            sent++;
        }
        return sent;
    }
}
