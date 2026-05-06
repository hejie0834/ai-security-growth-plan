# Embedding + Qdrant 向量数据库学习项目

## 项目简介

第5周学习项目：掌握Embedding原理和Qdrant向量数据库操作。

## 技术栈

- Java 17
- Spring Boot 3.2
- Qdrant Java Client
- OkHttp（调用Embedding API）
- Docker（运行Qdrant）

## 快速开始

### 1. 启动Qdrant

```bash
cd docker && docker-compose up -d
```

验证：`curl http://localhost:6333/healthz`

### 2. 配置API Key

编辑 `application.yml`，填入你的 SiliconFlow API Key。

### 3. 启动项目

IDEA里运行 `EmbeddingDemoApplication.java`

### 4. 测试

按 `test.http` 里的顺序测试：

1. 初始化示例数据
2. 相似度搜索
3. 查看搜索结果

## 核心接口

| 接口 | 方法 | 功能 |
|------|------|------|
| /api/vector/embed | POST | 文本转向量 |
| /api/vector/insert | POST | 插入知识到向量库 |
| /api/vector/search | POST | 相似度搜索 |
| /api/vector/init-sample | POST | 初始化10条示例数据 |

## 学习要点

1. Embedding把文本变成一组数字，语义相近的文本数字也相近
2. 余弦相似度衡量两个向量的接近程度（0-1）
3. Qdrant是向量数据库，专门存储和搜索向量
4. 相似度搜索是RAG的基础（先搜索再生成）
