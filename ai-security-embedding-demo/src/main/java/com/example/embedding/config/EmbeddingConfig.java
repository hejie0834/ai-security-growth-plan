package com.example.embedding.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmbeddingConfig {
    @Value("${embedding.api-key}") private String apiKey;
    @Value("${embedding.base-url}") private String baseUrl;
    @Value("${embedding.model}") private String model;
    @Value("${embedding.dimension}") private int dimension;
    @Value("${qdrant.host}") private String qdrantHost;
    @Value("${qdrant.port}") private int qdrantPort;
    @Value("${qdrant.collection}") private String collection;

    public String getApiKey() { return apiKey; }
    public String getBaseUrl() { return baseUrl; }
    public String getModel() { return model; }
    public int getDimension() { return dimension; }
    public String getQdrantHost() { return qdrantHost; }
    public int getQdrantPort() { return qdrantPort; }
    public String getCollection() { return collection; }
}
