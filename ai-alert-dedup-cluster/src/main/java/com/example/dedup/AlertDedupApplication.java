package com.example.dedup;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AlertDedupApplication {

    public static void main(String[] args) {
        SpringApplication.run(AlertDedupApplication.class, args);
    }
}
