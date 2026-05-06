# Embedding + Qdrant 向量数据库学习项目

## 项目简介

第5周学习项目：掌握Embedding原理、Qdrant向量数据库操作、关键词检索和混合检索。

## 技术栈

- Java 17
- Spring Boot 3.2
- OkHttp（调用Embedding API和Qdrant REST API）
- Docker（运行Qdrant）

## 快速开始

### 1. 启动Qdrant

```bash
cd docker && docker-compose up -d
```

验证：`curl http://localhost:6333/healthz`

### 2. 配置API Key

编辑 `application.yml`，填入你的真实Key。

### 3. 启动项目

IDEA里运行 `EmbeddingDemoApplication.java`

### 4. 测试

按 `test.http` 里的顺序测试：

1. 初始化示例数据
2. 测试三种搜索方式
3. 对比搜索效果

## 核心接口

| 接口 | 方法 | 功能 |
|------|------|------|
| /api/vector/embed | POST | 文本转向量（查看Embedding效果） |
| /api/vector/insert | POST | 插入知识到向量库和BM25索引 |
| /api/vector/search | POST | 向量相似度搜索（语义搜索） |
| /api/vector/search/bm25 | POST | 关键词搜索（BM25精确匹配） |
| /api/vector/search/hybrid | POST | 混合搜索（向量+关键词） |
| /api/vector/init-sample | POST | 初始化10条安全知识 |

## 三种搜索方式对比

### 1. 向量搜索（语义搜索）

```json
POST /api/vector/search
{"query": "怎么防止SQL注入攻击", "limit": 3, "threshold": 0.5}
```

**原理：** Embedding → 向量 → 余弦相似度

**优点：** 能理解语义，"SQL注入"和"SQL Injection"能匹配

**缺点：** 可能不够精确，有时会返回语义相关但关键词不匹配的结果

### 2. 关键词搜索（BM25）

```json
POST /api/vector/search/bm25
{"query": "SQL注入防护", "limit": 3}
```

**原理：** BM25算法，基于词频(TF)和逆文档频率(IDF)

**优点：** 精确匹配关键词，速度快

**缺点：** 理解不了语义，"SQL注入"匹配不了"SQL Injection"

### 3. 混合搜索（向量+关键词）

```json
POST /api/vector/search/hybrid
{"query": "SQL注入防护", "limit": 3, "vector_weight": 0.6, "bm25_weight": 0.4}
```

**原理：** 向量检索Top20 + 关键词检索Top20 → RRF合并 → 重排序

**优点：** 既保证语义相关，又保证关键词精确

**缺点：** 计算量稍大

### 搜索方式选择

| 场景 | 推荐方式 | 原因 |
|------|---------|------|
| 用户自然语言查询 | 混合搜索 | 语义+关键词双重保障 |
| 精确关键词匹配 | BM25 | 速度快，结果精确 |
| 跨语言搜索 | 向量搜索 | 语义搜索不受语言限制 |
| 实时告警匹配 | BM25 | 速度快，延迟低 |

## 安全场景应用

### 1. 告警相似度匹配

```
新告警：[WAF] SQL Injection from 192.168.1.100
   ↓
向量搜索：找到语义相似的历史告警
   ↓
判断：这是一条重复告警，可以合并处理
```

### 2. 安全知识检索（RAG）

```
用户问题："怎么配置WAF防SQL注入"
   ↓
混合搜索：找到最相关的安全文档
   ↓
LLM：基于检索到的文档生成回答
```

### 3. 威胁情报匹配

```
新发现的IP：185.100.87.41
   ↓
向量搜索：在威胁情报库中搜索相似描述
   ↓
判断：这个IP与APT28组织相关
```

## 学习要点

1. **Embedding** 把文本变成一组数字，语义相近的文本数字也相近
2. **余弦相似度** 衡量两个向量的接近程度（0-1），>0.9几乎相同
3. **Qdrant** 向量数据库，存储和搜索向量
4. **BM25** 经典的关键词检索算法，基于词频和逆文档频率
5. **RRF** Reciprocal Rank Fusion，合并多个检索结果的算法
6. **混合检索** 向量+关键词，效果最好，是RAG系统的标配
