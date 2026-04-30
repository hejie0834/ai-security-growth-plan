# AI安全学习第1周 - Java调用大模型API

## 项目简介

这是AI安全成长计划的第一个项目，目标是掌握：
- Java通过HTTP调用大模型API（同步模式）
- 流式响应SSE（打字机效果）
- 理解Token、Temperature、MaxTokens等核心参数
- 对比不同模型的效果和价格

## 技术栈

- Java 17
- Spring Boot 3.2
- OkHttp（HTTP客户端）
- DeepSeek API（兼容OpenAI格式，便宜）

## 快速开始

### 1. 获取API Key

注册DeepSeek账号，获取API Key：
https://platform.deepseek.com/

### 2. 配置API Key

编辑 `src/main/resources/application.yml`：

```yaml
llm:
  api-key: sk-xxxxxxxxxxxxxxxx  # 替换为你的真实Key
```

或者通过环境变量：
```bash
set LLM_API_KEY=sk-xxxxxxxxxxxxxxxx
```

### 3. 启动项目

```bash
mvn spring-boot:run
```

### 4. 测试接口

**同步接口**（用curl或Postman）：
```bash
curl -X POST http://localhost:8080/api/alert/analyze \
  -H "Content-Type: application/json" \
  -d "{\"alertContent\": \"2024-01-15 10:23:45 [WAF] SQL Injection detected from 192.168.1.100: GET /api/user?id=1' OR '1'='1 --\"}"
```

**流式接口**（打字机效果）：
```bash
curl -N "http://localhost:8080/api/alert/stream?content=WAF检测到SQL注入攻击，来源IP 192.168.1.100，请求路径/api/user?id=1' OR '1'='1 --"
```

**通用对话接口**（测试用）：
```bash
curl -X POST http://localhost:8080/api/alert/chat \
  -H "Content-Type: application/json" \
  -d "{\"message\": \"你好，介绍一下你自己\"}"
```

## 项目结构

```
src/main/java/com/example/aidemo/
├── AiSecurityLlmDemoApplication.java  # 启动类
├── config/
│   └── LlmConfig.java                 # API配置（读取yml中的配置）
├── controller/
│   └── AlertAnalysisController.java   # 控制器（同步接口 + 流式接口）
├── model/
│   ├── AlertAnalysisRequest.java      # 请求模型
│   └── AlertAnalysisResponse.java     # 响应模型
└── service/
    ├── LlmService.java                # 同步调用服务（重点看这个）
    └── LlmStreamService.java          # 流式调用服务（SSE）
```

## 核心学习点

### 1. OpenAI兼容格式的请求体

```json
{
  "model": "deepseek-chat",
  "messages": [
    {"role": "system", "content": "你是安全分析师"},
    {"role": "user", "content": "分析这条告警..."}
  ],
  "max_tokens": 1024,
  "temperature": 0.3,
  "stream": false
}
```

这个格式几乎所有大模型都支持：DeepSeek、通义千问、智谱、OpenAI、Moonshot。

### 2. Token、Temperature、MaxTokens

- **Token**：大模型处理文字的最小单位。1个汉字约1-2个token。
- **MaxTokens**：限制AI最多生成多少token。设太小回答会被截断，设太大浪费钱。
- **Temperature**：控制随机性。0=最确定，1=最随机。安全场景建议0.1-0.3。

### 3. 流式响应原理

```
客户端发送 stream=true
  ↓
大模型返回多行数据：
  data: {"choices":[{"delta":{"content":"你"}}]}
  data: {"choices":[{"delta":{"content":"好"}}]}
  data: [DONE]
  ↓
服务端逐行读取，实时推送给前端
  ↓
前端实现"打字机效果"
```

## 测试告警数据

`src/main/resources/test-alerts.json` 包含5条模拟告警，涵盖：
- SQL注入
- 端口扫描
- XSS攻击
- 文件篡改
- 暴力破解

可以用来测试不同告警类型的分析效果。

## 下一步

- [ ] 用Postman测试所有接口
- [ ] 修改Temperature参数，观察输出变化
- [ ] 修改MaxTokens，观察截断效果
- [ ] 把模型换成通义千问，对比效果
- [ ] 阅读LlmService.java的注释，理解每一步的原理
