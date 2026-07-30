package com.example.dedup.service;

import com.example.dedup.model.DedupResult;
import com.example.dedup.model.SecurityAlert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExactDedupService {

    private final StringRedisTemplate redisTemplate;

    @Value("${dedup.exact-window-minutes:5}")
    private int windowMinutes;

    public DedupResult check(SecurityAlert alert) {
        String fingerprint = md5(alert.toFingerprintText());
        String key = "alert:dedup:" + fingerprint;

        Boolean isNew = redisTemplate.opsForValue()
                .setIfAbsent(key, "1", windowMinutes, TimeUnit.MINUTES);

        if (Boolean.TRUE.equals(isNew)) {
            log.info("[精确去重] 新告警: id={}, fingerprint={}", alert.getId(), fingerprint);
            return DedupResult.NEW;
        } else {
            redisTemplate.opsForValue().increment(key);
            log.info("[精确去重] 重复告警: id={}, fingerprint={}", alert.getId(), fingerprint);
            return DedupResult.DUPLICATE;
        }
    }

    private String md5(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("MD5算法不可用", e);
        }
    }
}
