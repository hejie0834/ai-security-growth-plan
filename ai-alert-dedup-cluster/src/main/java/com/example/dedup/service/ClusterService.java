package com.example.dedup.service;

import com.example.dedup.model.AlertCluster;
import com.example.dedup.model.SecurityAlert;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 智能聚类服务（第3层）
 *
 * 原理：
 * 1. 收集一个时间窗口内的告警（如最近10分钟）
 * 2. 用LLM判断哪些告警属于同一攻击事件
 * 3. 自动生成聚类名称和摘要
 *
 * 学习要点：
 * - LLM聚类适合"需要理解上下文"的场景
 * - 攒一个时间窗口批量发给LLM，比逐条调用更高效
 * - prompt里要求返回JSON，方便Java解析
 */
@Service
public class ClusterService {

    private final LlmService llmService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ClusterService(LlmService llmService) {
        this.llmService = llmService;
    }

    /**
     * 对一批告警进行聚类
     */
    public List<AlertCluster> clusterAlerts(List<SecurityAlert> alerts) {
        if (alerts.isEmpty()) {
            return Collections.emptyList();
        }
        if (alerts.size() == 1) {
            SecurityAlert a = alerts.get(0);
            return List.of(AlertCluster.builder()
                .name(a.getAttackType())
                .summary(a.getContent())
                .severity("low")
                .alertIds(List.of(a.getId()))
                .recommendedAction("仅记录日志")
                .build());
        }

        // 1. 格式化告警列表
        String alertList = formatAlertList(alerts);

        // 2. 构造聚类提示词
        String prompt = buildClusterPrompt(alertList);

        // 3. 调用LLM
        String systemMsg = "你是资深安全分析师，擅长对安全告警进行分组和归类分析。请严格按照JSON格式返回结果。";
        String result = llmService.chat(systemMsg, prompt);

        // 4. 解析结果
        return parseClusterResult(result, alerts);
    }

    private String buildClusterPrompt(String alertList) {
        return """
            请对以下安全告警进行分析和分组。

            分组规则：
            1. 同一来源IP的相似攻击行为归为一组
            2. 同一攻击者的不同攻击阶段归为一组（如扫描后跟暴力破解）
            3. 针对同一目标系统的攻击归为一组
            4. 完全无关的告警各自独立成组

            告警列表：
            %s

            请严格按照以下JSON格式返回，不要有其他文字：
            {
              "clusters": [
                {
                  "name": "聚类名称（简短描述）",
                  "summary": "一句话摘要",
                  "severity": "high|medium|low",
                  "alert_ids": ["alert-001", "alert-002"],
                  "recommended_action": "建议处置措施"
                }
              ]
            }
            """.formatted(alertList);
    }

    private String formatAlertList(List<SecurityAlert> alerts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < alerts.size(); i++) {
            SecurityAlert a = alerts.get(i);
            sb.append(String.format(
                "[%d] ID:%s | 时间:%s | 来源:%s | 类型:%s | 内容:%s\n",
                i + 1, a.getId(), a.getTimestamp(),
                a.getSourceIp(), a.getAttackType(), a.getContent()
            ));
        }
        return sb.toString();
    }

    private List<AlertCluster> parseClusterResult(String json, List<SecurityAlert> alerts) {
        Set<String> allIds = new HashSet<>();
        for (SecurityAlert a : alerts) {
            allIds.add(a.getId());
        }

        try {
            String cleanJson = json.trim();
            if (cleanJson.startsWith("```")) {
                cleanJson = cleanJson.replaceAll("```json?\\?\n?", "").replaceAll("```", "").trim();
            }

            JsonNode root = objectMapper.readTree(cleanJson);
            JsonNode clustersNode = root.path("clusters");

            List<AlertCluster> clusters = new ArrayList<>();
            for (JsonNode node : clustersNode) {
                String name = node.path("name").asText("未命名");
                String summary = node.path("summary").asText("");
                String severity = node.path("severity").asText("low");
                String action = node.path("recommended_action").asText("记录日志");

                List<String> alertIds = new ArrayList<>();
                for (JsonNode idNode : node.path("alert_ids")) {
                    String id = idNode.asText();
                    if (allIds.contains(id)) {
                        alertIds.add(id);
                    }
                }

                if (!alertIds.isEmpty()) {
                    clusters.add(AlertCluster.builder()
                        .name(name).summary(summary).severity(severity)
                        .alertIds(alertIds).recommendedAction(action)
                        .build());
                }
            }

            return clusters.isEmpty() ? defaultCluster(alerts) : clusters;

        } catch (Exception e) {
            return defaultCluster(alerts);
        }
    }

    private List<AlertCluster> defaultCluster(List<SecurityAlert> alerts) {
        List<String> ids = alerts.stream().map(SecurityAlert::getId).toList();
        return List.of(AlertCluster.builder()
            .name("未分类告警")
            .summary("LLM聚类解析失败，所有告警归为默认组")
            .severity("medium")
            .alertIds(ids)
            .recommendedAction("人工审查")
            .build());
    }
}
