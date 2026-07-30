package com.example.dedup.config;

import lombok.Data;
import okhttp3.OkHttpClient;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

@Data
@Configuration
@ConfigurationProperties(prefix = "qdrant")
public class QdrantConfig {

    private String host = "localhost";
    private int port = 6334;
    private String collection = "alert_vectors";

    public String getBaseUrl() {
        return "http://" + host + ":" + port;
    }

    @Bean
    public OkHttpClient qdrantHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
    }
}
