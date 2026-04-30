package com.example.aidemo.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * 结构化输出解析工具类
 *
 * 学习要点：
 * 1. 大模型返回的内容不一定是标准JSON，需要清理后再解析
 * 2. 解析后要校验必填字段是否存在
 * 3. 解析失败时要降级处理，不能直接抛异常
 *
 * 这个工具类是通用的，任何需要解析大模型JSON输出的地方都可以用。
 */
public class StructuredOutputParser {

    private static final Logger log = LoggerFactory.getLogger(StructuredOutputParser.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 解析大模型返回的JSON字符串
     *
     * 处理流程：
     * 1. 清理markdown标记（```json ... ```）
     * 2. 尝试直接解析
     * 3. 如果失败，尝试提取第一个JSON对象
     * 4. 如果还是失败，返回空Optional
     *
     * @param llmOutput 大模型返回的原始文本
     * @return 解析后的JsonNode，如果解析失败返回Optional.empty()
     */
    public static Optional<JsonNode> parse(String llmOutput) {
        if (llmOutput == null || llmOutput.isBlank()) {
            return Optional.empty();
        }

        // 第1步：清理markdown标记
        String cleaned = cleanMarkdown(llmOutput).trim();

        // 第2步：尝试直接解析
        try {
            JsonNode node = objectMapper.readTree(cleaned);
            return Optional.of(node);
        } catch (JsonProcessingException e) {
            log.debug("直接解析失败，尝试提取JSON对象: {}", e.getMessage());
        }

        // 第3步：尝试从文本中提取第一个JSON对象
        String json = extractJsonObject(cleaned);
        if (json != null) {
            try {
                JsonNode node = objectMapper.readTree(json);
                return Optional.of(node);
            } catch (JsonProcessingException e) {
                log.warn("提取JSON对象后解析仍然失败: {}", e.getMessage());
            }
        }

        log.warn("无法解析大模型输出为JSON，原始内容: {}", llmOutput);
        return Optional.empty();
    }

    /**
     * 解析并校验必填字段
     *
     * @param llmOutput 大模型返回的原始文本
     * @param requiredFields 必填字段列表
     * @return 解析结果，包含JsonNode和缺失的字段
     */
    public static ParseResult parseAndValidate(String llmOutput, String... requiredFields) {
        Optional<JsonNode> nodeOpt = parse(llmOutput);

        if (nodeOpt.isEmpty()) {
            return ParseResult.failure("无法解析为JSON格式");
        }

        JsonNode node = nodeOpt.get();

        // 检查必填字段
        List<String> missingFields = new ArrayList<>();
        for (String field : requiredFields) {
            if (!node.has(field) || node.get(field).isNull() || node.get(field).asText().isEmpty()) {
                missingFields.add(field);
            }
        }

        if (!missingFields.isEmpty()) {
            return ParseResult.partialSuccess(node, missingFields);
        }

        return ParseResult.success(node);
    }

    /**
     * 安全地获取JSON字段值，带默认值
     *
     * @param node JSON节点
     * @param fieldName 字段名
     * @param defaultValue 默认值
     * @return 字段值，如果不存在返回默认值
     */
    public static String getString(JsonNode node, String fieldName, String defaultValue) {
        if (node == null || !node.has(fieldName) || node.get(fieldName).isNull()) {
            return defaultValue;
        }
        return node.get(fieldName).asText(defaultValue);
    }

    /**
     * 安全地获取JSON字段值
     */
    public static String getString(JsonNode node, String fieldName) {
        return getString(node, fieldName, null);
    }

    // ========== 私有方法 ==========

    /**
     * 清理markdown代码块标记
     *
     * 大模型经常返回这样的内容：
     * ```json
     * {"severity":"high",...}
     * ```
     * 需要把 ```json 和 ``` 去掉
     */
    private static String cleanMarkdown(String text) {
        text = text.trim();

        // 处理 ```json ... ```
        if (text.startsWith("```json")) {
            text = text.substring(7);
        } else if (text.startsWith("```JSON")) {
            text = text.substring(7);
        } else if (text.startsWith("```")) {
            text = text.substring(3);
        }

        if (text.endsWith("```")) {
            text = text.substring(0, text.length() - 3);
        }

        return text.trim();
    }

    /**
     * 从文本中提取第一个JSON对象
     *
     * 有时大模型会返回：
     * "以下是分析结果：\n\n{"severity":"high",...}\n\n以上是分析结果。"
     * 需要从中提取出 {...} 部分
     */
    private static String extractJsonObject(String text) {
        int start = text.indexOf('{');
        if (start == -1) return null;

        int depth = 0;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') depth++;
            else if (c == '}') depth--;

            if (depth == 0) {
                return text.substring(start, i + 1);
            }
        }
        return null;
    }

    /**
     * 解析结果类
     */
    public static class ParseResult {
        private final boolean success;
        private final JsonNode data;
        private final List<String> missingFields;
        private final String errorMessage;

        private ParseResult(boolean success, JsonNode data, List<String> missingFields, String errorMessage) {
            this.success = success;
            this.data = data;
            this.missingFields = missingFields;
            this.errorMessage = errorMessage;
        }

        public static ParseResult success(JsonNode data) {
            return new ParseResult(true, data, Collections.emptyList(), null);
        }

        public static ParseResult partialSuccess(JsonNode data, List<String> missingFields) {
            return new ParseResult(false, data, missingFields, null);
        }

        public static ParseResult failure(String errorMessage) {
            return new ParseResult(false, null, Collections.emptyList(), errorMessage);
        }

        public boolean isSuccess() { return success; }
        public boolean isPartialSuccess() { return data != null && !success; }
        public JsonNode getData() { return data; }
        public List<String> getMissingFields() { return missingFields; }
        public String getErrorMessage() { return errorMessage; }

        /**
         * 获取字段值，带默认值
         */
        public String getString(String fieldName, String defaultValue) {
            return StructuredOutputParser.getString(data, fieldName, defaultValue);
        }
    }
}
