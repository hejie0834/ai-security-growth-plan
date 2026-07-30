package com.example.dedup.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SecurityAlert {

    private String id;
    private String sourceIp;
    private String attackType;
    private String targetPath;
    private int targetPort;
    private String content;
    private LocalDateTime timestamp;

    public String toFingerprintText() {
        return sourceIp + "|" + attackType + "|" + targetPath + "|" + targetPort;
    }

    public String toEmbeddingText() {
        return String.format("攻击类型:%s 源IP:%s 目标端口:%d 目标路径:%s 详情:%s",
                attackType, sourceIp, targetPort, targetPath, content);
    }
}
