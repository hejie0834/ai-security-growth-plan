# AI安全告警摘要器

## 项目简介

第3周学习项目：用Java + Kafka + 大模型API构建一个端到端的安全告警摘要系统。

## 架构

```
┌─────────────┐    ┌──────────────┐    ┌───────────────┐    ┌──────────────┐
│ 模拟告警生产  │───▶│ Kafka        │───▶│ 告警消费者     │───▶│ 大模型API    │
│ (Producer)   │    │ (raw-alerts) │    │ (Consumer)    │    │ (LLM分析)   │
└─────────────┘    └──────────────┘    └───────────────┘    └──────┬───────┘
                                                                   │
                                                                   ▼
┌─────────────┐    ┌──────────────┐    ┌───────────────┐
│ 查询接口     │◀───│ H2数据库      │◀───│ 存储结果       │
│ (REST API)  │    │ (内存)       │    │ (写DB)        │
└─────────────┘    └──────────────┘    └───────────────┘
```

## 学习要点

1. **Kafka基础**：生产者、消费者、Topic、消息序列化
2. **Spring Kafka**：@KafkaListener、KafkaTemplate、消息处理
3. **端到端流程**：从消息队列读取 → AI分析 → 存储 → 查询
4. **Docker Compose**：一键部署多个服务

## 快速开始

### 方式1：本地运行（需要Kafka）

1. 启动Kafka（用Docker）：
```bash
cd docker && docker-compose up -d zookeeper kafka
```

2. 配置API Key：
编辑 `application.yml`，填入你的LLM API Key

3. 启动项目：
```bash
mvn spring-boot:run
```

### 方式2：Docker Compose一键部署

```bash
export LLM_API_KEY=sk-xxxx
cd docker && docker-compose up -d
```

## 接口说明

| 接口 | 方法 | 说明 |
|------|------|------|
| /api/alerts | GET | 查询最近20条告警 |
| /api/alerts/severity/{s} | GET | 按严重级别查询 |
| /api/alerts/stats | GET | 统计告警数量 |
| /api/alerts/send | POST | 手动发送一条告警 |
| /api/alerts/send-batch?count=5 | POST | 批量发送模拟告警 |
| /api/alerts/health | GET | 健康检查 |

## 测试

```bash
# 批量发送5条告警
curl -X POST "http://localhost:8081/api/alerts/send-batch?count=5"

# 等待LLM分析完成（约30秒），然后查询
curl http://localhost:8081/api/alerts

# 统计
curl http://localhost:8081/api/alerts/stats
```

## 技术栈

- Java 17
- Spring Boot 3.2
- Spring Kafka
- H2 Database（内存数据库）
- OkHttp（调用大模型API）
- Docker Compose
