package com.example.dedup.config;

import lombok.Data;
import okhttp3.OkHttpClient;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

@Data
@Configuration
@ConfigurationProperties(prefix = "llm")
public class LlmConfig {

    private String apiKey;
    private String baseUrl = "https://api.siliconflow.cn/v1";
    private String model = "deepseek-ai/DeepSeek-V3";
    private String embeddingModel = "BAAI/bge-m3";
    private int maxTokens = 2048;
    private double temperature = 0.1;

    @Bean
    public OkHttpClient llmHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
    }
}
