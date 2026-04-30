# 第1周学习笔记 —— Java调用大模型API

> 日期：2026-04-29
> 项目：ai-security-llm-demo
> 目标：掌握Java通过HTTP调用大模型API，理解同步调用和流式响应

---

## 一、核心知识点

### 1.1 大模型API的请求格式（OpenAI兼容格式）

几乎所有主流大模型（DeepSeek、通义千问、智谱、OpenAI、Moonshot）都用同一套请求格式：

```json
{
  "model": "deepseek-chat",
  "messages": [
    {"role": "system", "content": "你是一名资深安全分析师"},
    {"role": "user", "content": "分析这条告警..."}
  ],
  "max_tokens": 1024,
  "temperature": 0.3,
  "stream": false
}
```

**三个角色：**
| 角色       | 作用                       | 举例                          |
|-----------|---------------------------|-------------------------------|
| system    | 定义AI的身份和行为规则       | "你是安全分析师，按JSON格式返回" |
| user      | 用户的输入                  | "分析这条SQL注入告警"          |
| assistant | AI之前的回答（多轮对话用）    | 上一轮AI的回复                 |

### 1.2 三个核心参数

#### Token（令牌）
- 大模型处理文字的最小单位，不是按"字"或"词"算的
- 1个汉字 ≈ 1~2个token，1个英文单词 ≈ 1个token
- 计费单位：按token数量收费，输入和输出分别计费
- DeepSeek价格：输入 1元/百万token，输出 2元/百万token（极便宜）

#### MaxTokens（最大生成长度）
- 限制AI最多生成多少token
- 设太小 → 回答被截断（比如只说了半句话）
- 设太大 → 浪费钱，且AI可能说废话
- 安全场景建议：512~1024

#### Temperature（温度）
- 控制AI回答的"随机性"
- 0.0 = 最确定，每次回答几乎一样（适合安全分析、代码生成）
- 0.7 = 适中（适合一般对话）
- 1.0 = 最随机，有创造性但不稳定（适合写故事）
- **安全场景建议：0.1~0.3**，我们需要确定性高的分析结果

### 1.3 大模型返回格式

```json
{
  "id": "chatcmpl-xxx",
  "choices": [
    {
      "message": {
        "role": "assistant",
        "content": "AI生成的回答内容"
      },
      "finish_reason": "stop"
    }
  ],
  "usage": {
    "prompt_tokens": 150,
    "completion_tokens": 80,
    "total_tokens": 230
  }
}
```

**关键字段：**
- `choices[0].message.content` → AI的回答文本（我们主要用这个）
- `usage.total_tokens` → 本次调用消耗的总token数（用于成本监控）
- `finish_reason` → "stop"正常结束，"length"被max_tokens截断了

### 1.4 同步调用 vs 流式调用

| 对比项     | 同步调用                    | 流式调用（SSE）                |
|-----------|---------------------------|-------------------------------|
| 用户体验   | 等几秒才看到完整回答         | 边生成边显示，打字机效果        |
| 适用场景   | 后端内部调用（如Kafka消费）   | 前端页面展示                   |
| 技术实现   | 普通HTTP POST              | stream=true + SSE逐行推送     |
| 超时设置   | 60秒够用                   | 需要120秒甚至更长              |
| 实际产品   | 用得少                     | **用得非常多**                 |

**流式响应的数据格式：**
```
data: {"choices":[{"delta":{"content":"你"}}]}
data: {"choices":[{"delta":{"content":"好"}}]}
data: {"choices":[{"delta":{"content":"，我"}}]}
data: {"choices":[{"delta":{"content":"是"}}]}
data: [DONE]
```

注意：流式用的是 `delta.content`（增量），不是 `message.content`（完整）。

### 1.5 OkHttp客户端配置

```java
new OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)   // 建立连接超时
    .readTimeout(60, TimeUnit.SECONDS)      // 读取响应超时（大模型需要时间生成）
    .writeTimeout(10, TimeUnit.SECONDS)     // 发送请求超时
    .build();
```

**关键点：** 大模型接口响应慢（1~10秒），readTimeout 不能设太短，否则请求会超时失败。

### 1.6 大模型返回内容的清理

大模型经常在JSON外面包裹 markdown 代码块标记：

````
```json
{"severity":"high","type":"sql_injection"}
```
````

所以解析前要清理：

```java
private String cleanJsonContent(String content) {
    content = content.trim();
    if (content.startsWith("```json")) {
        content = content.substring(7);
    } else if (content.startsWith("```")) {
        content = content.substring(3);
    }
    if (content.endsWith("```")) {
        content = content.substring(0, content.length() - 3);
    }
    return content.trim();
}
```

### 1.7 SSE（Server-Sent Events）原理

```
[客户端]                          [服务端]                      [大模型]
   |                                 |                            |
   |--- GET /stream ---------------->|                            |
   |                                 |--- POST stream=true ------>|
   |                                 |                            |
   |                                 |<-- data: {"delta":"你"} ---|
   |<-- data: "你" ------------------|                            |
   |                                 |                            |
   |                                 |<-- data: {"delta":"好"} ---|
   |<-- data: "好" ------------------|                            |
   |                                 |                            |
   |                                 |<-- data: [DONE] -----------|
   |<-- event: done -----------------|                            |
   |--- 关闭连接 --------------------|                            |
```

**前端接收代码示例（JavaScript）：**
```javascript
const es = new EventSource('/api/alert/stream?content=SQL注入告警');
es.addEventListener('message', (e) => {
    document.getElementById('result').innerHTML += e.data;
});
es.addEventListener('done', () => {
    es.close();  // 关闭连接
});
```

---

## 二、关键代码解读

### 2.1 LlmService.java —— 同步调用核心流程

```java
// 第1步：构造请求体
String requestBody = objectMapper.writeValueAsString(Map.of(
    "model", config.getModel(),
    "messages", new Object[]{
        Map.of("role", "system", "content", systemPrompt),
        Map.of("role", "user",   "content", userPrompt)
    },
    "max_tokens", config.getMaxTokens(),
    "temperature", config.getTemperature()
));

// 第2步：构造HTTP请求（注意Authorization头）
Request request = new Request.Builder()
    .url(config.getBaseUrl() + "/chat/completions")
    .addHeader("Authorization", "Bearer " + config.getApiKey())
    .addHeader("Content-Type", "application/json")
    .post(RequestBody.create(requestBody, MediaType.parse("application/json")))
    .build();

// 第3步：发送请求并获取响应
try (Response response = httpClient.newCall(request).execute()) {
    String responseBody = response.body().string();
    // 第4步：解析JSON，提取 choices[0].message.content
    JsonNode root = objectMapper.readTree(responseBody);
    String content = root.path("choices").get(0).path("message").path("content").asText();
}
```

**为什么要try-with-resources？** Response是Closeable，不关闭会泄漏连接。

### 2.2 LlmStreamService.java —— 流式调用核心流程

```java
// 关键区别：stream=true
requestBody.put("stream", true);

// 逐行读取流式响应
BufferedReader reader = new BufferedReader(
    new InputStreamReader(response.body().byteStream()));

String line;
while ((line = reader.readLine()) != null) {
    if (line.startsWith("data: ")) {
        String data = line.substring(6).trim();

        if ("[DONE]".equals(data)) {
            break;  // 流式结束
        }

        // 提取增量内容
        var root = objectMapper.readTree(data);
        String content = root.path("choices").get(0).path("delta").path("content").asText();

        // 实时推送给前端
        emitter.send(SseEmitter.event().name("message").data(content));
    }
}
```

**注意 `delta` vs `message`：**
- 同步返回用 `choices[0].message.content`
- 流式返回用 `choices[0].delta.content`（每次只返回一小段）

### 2.3 结构化输出的prompt设计

```java
String systemPrompt = """
    你是一名资深安全分析师，负责分析安全告警。
    
    请严格按照以下JSON格式返回分析结果，不要包含其他内容：
    {
      "severity": "high|medium|low",
      "type": "攻击类型",
      "summary": "一句话摘要",
      "suggestion": "处置建议"
    }
    
    判断规则：
    - high: 确认是攻击，可能导致数据泄露
    - medium: 疑似攻击，需进一步排查
    - low: 可能是误报或低风险
    """;
```

**设计要点：**
1. 明确指定输出格式（JSON schema）
2. 给出字段的可选值（high|medium|low）
3. 给出判断标准（减少AI的"自由发挥"）
4. 强调"不要包含其他内容"（减少废话）

---

## 三、遇到的典型问题及解决

### 问题1：API返回401
**原因：** API Key没配对，或者环境变量没生效
**解决：** 直接在application.yml里写死Key测试，确认能通再换环境变量

### 问题2：响应被截断
**原因：** max_tokens设太小了
**解决：** 调大max_tokens，或者优化prompt让AI回答更简洁

### 问题3：AI返回的不是标准JSON
**原因：** AI有时会在JSON外面加文字说明，比如"以下是分析结果：\n\n```json\n{...}\n```"
**解决：** 用cleanJsonContent()清理markdown标记，再用try-catch做降级处理

### 问题4：流式接口前端收不到数据
**原因：** 浏览器或Nginx可能有缓冲
**解决：** 用 `curl -N` 测试（-N 禁用缓冲），前端用EventSource而不是fetch

---

## 四、接口测试记录

### 测试命令

```bash
# 1. 健康检查
curl http://localhost:8080/api/alert/health

# 2. 同步分析告警
curl -X POST http://localhost:8080/api/alert/analyze \
  -H "Content-Type: application/json" \
  -d "{\"alertContent\": \"[WAF] SQL Injection from 192.168.1.100: GET /api/user?id=1' OR '1'='1 --\"}"

# 3. 流式分析告警
curl -N "http://localhost:8080/api/alert/stream?content=WAF检测到SQL注入攻击，来源192.168.1.100"

# 4. 通用对话
curl -X POST http://localhost:8080/api/alert/chat \
  -H "Content-Type: application/json" \
  -d "{\"message\": \"什么是SQL注入\"}"
```

### 测试数据（test-alerts.json）

| ID      | 类型       | 来源     | 描述               |
|---------|-----------|---------|-------------------|
| alert-001 | SQL注入   | WAF     | URL参数注入永真条件   |
| alert-002 | 端口扫描   | IDS     | 扫描多个敏感端口      |
| alert-003 | XSS攻击   | WAF     | 评论区注入恶意脚本    |
| alert-004 | 文件篡改   | HIDS    | /etc/passwd被修改   |
| alert-005 | 暴力破解   | Firewall | 5分钟内45次SSH失败  |

---

## 五、本周学习自查清单

- [ ] 能解释什么是Token、Temperature、MaxTokens
- [ ] 能说出OpenAI兼容格式的请求体结构
- [ ] 理解 system/user/assistant 三个角色的作用
- [ ] 知道同步调用和流式调用的区别和适用场景
- [ ] 知道流式返回用 `delta.content` 而不是 `message.content`
- [ ] 理解为什么要清理大模型返回的markdown标记
- [ ] 能用curl测试同步接口和流式接口
- [ ] 读完LlmService.java的每行代码和注释
- [ ] 读完LlmStreamService.java的每行代码和注释

---

## 六、下一步预告（第2周）

- 深入学习提示词工程（Prompt Engineering）
- 设计更复杂的prompt模板
- 让AI输出更可靠的结构化JSON
- 处理异常输出（AI不听话怎么办）
