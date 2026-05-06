# 第5周学习笔记 —— Embedding + 向量数据库

> 日期：2026-05-03
> 项目：ai-security-embedding-demo
> 目标：理解Embedding原理，掌握Qdrant向量数据库操作

---

## 一、什么是Embedding？

### 1.1 一句话解释

Embedding = 把文本变成一组数字（向量），语义相近的文本，数字也相近。

### 1.2 举例说明

```
"SQL注入攻击" → [0.12, -0.34, 0.56, 0.78, ...] （1536个数字）
"SQL Injection" → [0.11, -0.35, 0.55, 0.79, ...] （非常接近！）
"今天天气真好" → [0.89, 0.12, -0.45, 0.23, ...] （完全不同）
```

**类比理解：**
- 把文本想象成"地址"
- Embedding就是把地址转成"经纬度坐标"
- 语义相近的地址，经纬度也相近

### 1.3 为什么要用Embedding？

传统文本匹配的局限：
```
"SQL注入" 和 "SQL Injection" 
→ 关键词完全不匹配，但意思一样

"怎么防SQL注入" 和 "数据库安全防护方案"
→ 关键词不匹配，但高度相关
```

Embedding解决了这个问题：
```
"SQL注入" 的向量 和 "SQL Injection" 的向量
→ 余弦相似度 0.95（非常接近）

"怎么防SQL注入" 的向量 和 "数据库安全防护方案" 的向量
→ 余弦相似度 0.85（比较接近）
```

---

## 二、Embedding API调用

### 2.1 请求格式（OpenAI兼容）

```json
POST https://api.siliconflow.cn/v1/embeddings
Authorization: Bearer sk-xxxx
Content-Type: application/json

{
  "model": "BAAI/bge-m3",
  "input": "SQL注入攻击"
}
```

### 2.2 返回格式

```json
{
  "data": [
    {
      "embedding": [0.123, -0.456, 0.789, ...],
      "index": 0
    }
  ],
  "model": "BAAI/bge-m3",
  "usage": {
    "prompt_tokens": 4,
    "total_tokens": 4
  }
}
```

**关键字段：**
- `data[0].embedding` → 向量数组（通常1024或1536维）
- `usage.total_tokens` → 消耗的token数

### 2.3 常用Embedding模型

| 模型 | 维度 | 特点 | 价格 |
|------|------|------|------|
| BAAI/bge-m3 | 1024 | 多语言，中文效果好 | 0.5元/百万token |
| text-embedding-v3 | 1536 | 阿里百炼出品 | 0.7元/百万token |
| text-embedding-3-small | 1536 | OpenAI出品 | 0.02美元/百万token |

**安全场景推荐：** BAAI/bge-m3（SiliconFlow支持，中文效果好，价格便宜）

---

## 三、向量相似度计算

### 3.1 余弦相似度（最常用）

```
余弦相似度 = 两个向量的夹角余弦值

范围：-1 到 1
  1 → 完全相同
  0 → 完全无关
  -1 → 完全相反

安全场景阈值：
  > 0.9 → 几乎相同的告警（去重）
  0.7-0.9 → 相关的告警（聚类）
  < 0.5 → 不相关的告警
```

### 3.2 Java实现

```java
/**
 * 计算两个向量的余弦相似度
 */
public double cosineSimilarity(float[] a, float[] b) {
    double dotProduct = 0;
    double normA = 0;
    double normB = 0;
    for (int i = 0; i < a.length; i++) {
        dotProduct += a[i] * b[i];
        normA += a[i] * a[i];
        normB += b[i] * b[i];
    }
    return dotProduct / (Math.sqrt(normA) * Math.sqrt(normB));
}
```

---

## 四、Qdrant向量数据库

### 4.1 什么是Qdrant？

Qdrant是一个专门为向量搜索设计的数据库。

**类比：**
- MySQL → 存储和查询"文本、数字"
- Qdrant → 存储和查询"向量"，支持相似度搜索

### 4.2 核心概念

| 概念 | 类比 | 说明 |
|------|------|------|
| Collection | MySQL的表 | 存放向量的容器 |
| Point | MySQL的行 | 一条向量记录 |
| Vector | 字段 | 向量数据（float数组） |
| Payload | 字段 | 元数据（JSON，如告警来源、时间） |
| Search | SELECT查询 | 相似度搜索 |

### 4.3 用Docker启动Qdrant

```bash
docker run -d --name qdrant -p 6333:6333 -p 6334:6334 \
  -v /mnt/d/ai-security-growth-plan/qdrant_data:/qdrant/storage \
  qdrant/qdrant
```

### 4.4 Qdrant Java Client

```xml
<dependency>
    <groupId>io.qdrant</groupId>
    <artifactId>client</artifactId>
    <version>1.13.0</version>
</dependency>
```

### 4.5 Java操作示例

```java
// 1. 创建Collection
client.createCollectionAsync("security_knowledge",
    VectorParams.newBuilder()
        .setSize(1024)           // 向量维度
        .setDistance(Distance.Cosine)  // 余弦相似度
        .build());

// 2. 插入向量
client.upsertAsync("security_knowledge",
    List.of(PointStruct.newBuilder()
        .setId(id)
        .setVectors(floatVector(vector))
        .putAllPayload(Map.of(
            "content", Value.of("SQL注入防护方案..."),
            "source", Value.of("WAF规则手册")
        ))
        .build()));

// 3. 相似度搜索
client.searchAsync("search",
    SearchPoints.newBuilder()
        .setCollectionName("security_knowledge")
        .setVector(floatVector(queryVector))
        .setLimit(5)             // 返回Top5
        .setScoreThreshold(0.7f) // 最低相似度阈值
        .build());
```

---

## 五、安全场景应用

### 5.1 告警相似度匹配

```
新告警：[WAF] SQL Injection from 192.168.1.100: GET /api/user?id=1' OR '1'='1 --

Embedding → 向量 → 在Qdrant中搜索最相似的告警

找到：[WAF] SQL Injection from 10.0.0.50: GET /api/product?id=1' UNION SELECT * --
相似度：0.92

判断：这两条告警是同一类攻击，可以归为一组
```

### 5.2 安全知识检索

```
用户问题："怎么配置WAF防SQL注入"

Embedding → 向量 → 在安全知识库中搜索最相关的文档

找到：
1. "ModSecurity SQL注入规则配置指南"（相似度0.89）
2. "WAF策略最佳实践"（相似度0.82）
3. "SQL注入攻击原理"（相似度0.75）

把这3个文档拼接到prompt里，让LLM基于这些资料回答
→ 这就是RAG（检索增强生成）
```

---

## 六、本周学习自查清单

- [ ] 能解释什么是Embedding（一句话）
- [ ] 能说出Embedding和关键词匹配的区别
- [ ] 理解余弦相似度的含义和范围
- [ ] 能调用Embedding API把文本转向量
- [ ] 理解Qdrant的核心概念（Collection、Point、Vector、Payload）
- [ ] 能用Docker启动Qdrant
- [ ] 能用Java完成向量的插入和搜索
- [ ] 能说出Embedding在安全场景的2个应用
