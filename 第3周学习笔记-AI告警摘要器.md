# 第3周学习笔记 —— AI告警摘要器（Kafka + LLM）

> 日期：2026-05-01
> 项目：ai-security-alert-summarizer
> 目标：掌握Kafka基础，构建端到端的AI安全工具

---

## 一、本周学什么？

### 核心目标
把前两周学的东西串起来，做成一个**完整的产品**：

```
安全设备(WAF/IDS) → Kafka消息队列 → Java消费者 → 调用大模型分析 → 存入数据库 → 查询接口
```

### 新增技能
| 技能          | 重要性 | 说明                        |
|--------------|--------|---------------------------|
| Kafka基础     | ⭐⭐⭐⭐⭐ | 消息队列，解耦生产者和消费者      |
| Spring Kafka  | ⭐⭐⭐⭐⭐ | Spring Boot集成Kafka的框架    |
| JPA + H2      | ⭐⭐⭐⭐   | 数据库操作，存储分析结果        |
| Docker Compose | ⭐⭐⭐⭐  | 多容器部署（Kafka+Java服务）   |

---

## 二、Kafka基础

### 2.1 什么是Kafka？

Kafka是一个**消息队列**，类似于一个"邮局"：

```
生产者（寄信人）→ Kafka（邮局）→ 消费者（收信人）
```

在安全场景中：
```
WAF/IDS（产生告警）→ Kafka（消息队列）→ 告警分析服务（消费告警）
```

### 2.2 为什么用Kafka？

**不用Kafka（直接调用）：**
```
WAF → 分析服务（如果分析服务挂了，告警就丢了）
```

**用Kafka：**
```
WAF → Kafka（告警先存起来）→ 分析服务（服务恢复后再消费）
```

| 优势         | 说明                                |
|-------------|-------------------------------------|
| 解耦         | 生产者和消费者互不影响                  |
| 削峰         | 突发大量告警时，Kafka先存着，慢慢消费     |
| 可靠性        | 告警不会因为消费者挂掉而丢失             |
| 可扩展        | 可以加多个消费者并行处理                 |

### 2.3 Kafka核心概念

```
Topic（主题）= 邮箱
  ├── 分区0：[消息1, 消息4, 消息7]
  ├── 分区1：[消息2, 消息5, 消息8]
  └── 分区2：[消息3, 消息6, 消息9]

Producer（生产者）= 寄信人
  └── 往Topic里发消息

Consumer（消费者）= 收信人
  └── 从Topic里读消息

Consumer Group（消费者组）= 一组收信人
  └── 同一条消息只会被组内的一个消费者处理
```

**类比理解：**
| Kafka概念   | 类比          | 安全场景举例            |
|------------|--------------|----------------------|
| Topic      | 邮箱          | raw-alerts（原始告警）  |
| Producer   | 寄信人        | WAF设备               |
| Consumer   | 收信人        | 告警分析服务            |
| Partition  | 邮箱的分格     | 按来源IP分格存储        |
| Offset     | 信件编号       | 消费者读到第几条了       |
| Message    | 一封信        | 一条告警               |

---

## 三、Spring Kafka实战

### 3.1 依赖配置（pom.xml）

```xml
<dependency>
    <groupId>org.springframework.kafka</groupId>
    <artifactId>spring-kafka</artifactId>
</dependency>
```

### 3.2 application.yml配置

```yaml
spring:
  kafka:
    bootstrap-servers: localhost:9092    # Kafka地址
    consumer:
      group-id: alert-summarizer-group   # 消费者组ID
      auto-offset-reset: earliest        # 从最早的消息开始消费
      key-deserializer: ...StringDeserializer
      value-deserializer: ...StringDeserializer
    producer:
      key-serializer: ...StringSerializer
      value-serializer: ...StringSerializer
```

### 3.3 生产者（发送消息）

```java
@Service
public class AlertProducer {
    private final KafkaTemplate<String, String> kafkaTemplate;

    public void sendAlert(RawAlert alert) {
        String json = objectMapper.writeValueAsString(alert);
        // send(topic, key, value)
        kafkaTemplate.send("raw-alerts", alert.getId(), json);
    }
}
```

**学习点：**
- `KafkaTemplate.send(topic, key, value)` 发送消息
- key用于分区路由（相同key的消息进同一分区）
- value是消息内容（JSON字符串）

### 3.4 消费者（接收消息）

```java
@Service
public class AlertConsumer {
    @KafkaListener(topics = "raw-alerts", groupId = "alert-summarizer-group")
    public void consumeAlert(String message) {
        // message就是Kafka消息的value
        RawAlert alert = objectMapper.readValue(message, RawAlert.class);
        // 调用LLM分析...
        // 存入数据库...
    }
}
```

**学习点：**
- `@KafkaListener` 注解标记的方法会自动监听指定Topic
- 收到消息时自动调用方法
- 参数 `message` 就是消息的value部分

### 3.5 创建Topic

```java
@Configuration
public class KafkaConfig {
    @Bean
    public NewTopic rawAlertsTopic() {
        return new NewTopic("raw-alerts", 3, (short) 1);
        // 参数：名称, 分区数, 副本数
    }
}
```

---

## 四、项目架构详解

### 4.1 数据流

```
[AlertProducer]                   [AlertConsumer]
 sendAlert()    ──Kafka──>    consumeAlert()
 发送原始告警                    1. 反序列化
                               2. 调用LLM
                               3. 存入DB
                               4. 发送到输出Topic

[AlertController]                [AnalyzedAlertRepository]
 /api/alerts    ──JPA──>     查询分析结果
 查询接口                      统计告警数量
```

### 4.2 模拟告警数据

6种常见安全告警：

| 类型           | 来源       | 内容                              |
|---------------|-----------|----------------------------------|
| SQL注入        | WAF       | URL参数注入永真条件                  |
| XSS攻击        | WAF       | 评论区注入恶意脚本                   |
| 暴力破解        | Firewall  | 5分钟内45次SSH失败                  |
| 端口扫描        | IDS       | 扫描多个敏感端口                     |
| 文件篡改        | HIDS      | /etc/passwd被修改                  |
| 命令注入        | WAF       | ping参数注入系统命令                  |

### 4.3 定时发送

```java
@Scheduled(fixedRate = 30000)  // 每30秒执行一次
public void sendRandomAlert() {
    // 随机选一条告警模板，发送到Kafka
}
```

**学习点：** 实际场景中不需要定时器，告警是实时推送的。这里只是模拟。

---

## 五、Docker Compose

### 5.1 什么是Docker Compose？

用一个YAML文件定义和运行多个Docker容器：

```yaml
services:
  zookeeper:        # Kafka依赖
    image: confluentinc/cp-zookeeper:7.5.0
    
  kafka:            # 消息队列
    image: confluentinc/cp-kafka:7.5.0
    depends_on:
      - zookeeper   # 等zookeeper启动后再启动
    
  alert-summarizer: # Java服务
    build: .
    depends_on:
      - kafka       # 等kafka启动后再启动
```

### 5.2 常用命令

```bash
# 启动所有服务
docker-compose up -d

# 查看运行状态
docker-compose ps

# 查看日志
docker-compose logs -f alert-summarizer

# 停止所有服务
docker-compose down

# 重新构建并启动
docker-compose up -d --build
```

---

## 六、本周学习自查清单

- [ ] 能解释Kafka的核心概念（Topic、Producer、Consumer、Partition）
- [ ] 能说出Kafka在安全场景中的作用（解耦、削峰、可靠性）
- [ ] 理解@KafkaListener的用法和参数
- [ ] 理解KafkaTemplate.send()的用法
- [ ] 能说出整个告警摘要器的数据流
- [ ] 理解JPA的基本用法（@Entity、@Id、JpaRepository）
- [ ] 理解Docker Compose的作用和基本语法
- [ ] 能手动发送告警并查看分析结果

---

## 七、下一步预告（第4周后半 + 第5周）

- Docker Compose部署测试
- 效果评估（准确率、延迟、成本）
- 进入第5周：Embedding + 向量数据库
