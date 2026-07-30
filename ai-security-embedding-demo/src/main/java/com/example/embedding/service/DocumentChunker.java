package com.example.embedding.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 文档切片服务（升级版：递归分块 + 多级分隔符）
 *
 * 学习要点：
 * 1. 递归分块：优先按大分隔符切，切不动就用小分隔符，保证块大小一致
 * 2. 多级分隔符：\n\n → \n → 。→ ，逐级细分
 * 3. 重叠区域：相邻块之间有12.5%的重叠，避免边界信息丢失
 * 4. 配置推荐：chunkSize=256字符（中文），overlap=32字符（12.5%）
 *
 * 递归分块 vs 固定长度 vs 按段落：
 * - 按段落：简单但块大小不均匀（有的段落很长，有的很短）
 * - 固定长度：大小一致但可能切断句子
 * - 递归分块：既保证大小一致，又尽量在自然分隔符处切割 ★推荐
 */
@Service
public class DocumentChunker {

    private static final Logger log = LoggerFactory.getLogger(DocumentChunker.class);

    // 多级分隔符（按优先级从高到低）
    private static final String[] DEFAULT_SEPARATORS = {"\n\n", "\n", "。", "！", "？", "；", "，", "、", " "};

    /**
     * 文档块
     */
    public record DocumentChunk(
            String chunkId,      // 块ID（文档ID + 块序号）
            String content,      // 块内容
            String source,       // 文档来源
            String chapter,      // 章节标题
            int chunkIndex,      // 块在文档中的序号
            int totalChunks,     // 文档总块数
            Map<String, String> metadata  // 其他元数据
    ) {}

    // ============================================================
    // 第4种策略：递归分块 + 多级分隔符（生产推荐）
    // ============================================================

    /**
     * 递归分块（推荐，生产级方案）
     *
     * 原理：
     * 1. 优先按\n\n（段落）切
     * 2. 如果切出来的块>chunkSize，用\n再切
     * 3. 如果还>chunkSize，用。再切
     * 4. 如果还>chunkSize，用，再切
     * 5. 如果还>chunkSize，强制按字符截断
     *
     * 这样保证：
     * - 每个块都在chunkSize范围内
     * - 尽量在自然分隔符处切割（语义完整）
     * - 相邻块有overlap重叠（边界信息不丢失）
     *
     * @param docId 文档ID
     * @param content 文档内容
     * @param source 文档来源
     * @param chunkSize 目标块大小（字符数，推荐256）
     * @param overlap 重叠大小（字符数，推荐32，约12.5%）
     * @return 切片结果
     */
    public List<DocumentChunk> chunkRecursive(String docId, String content, String source,
                                               int chunkSize, int overlap) {
        // 第1步：递归分割
        List<String> rawChunks = recursiveSplit(content, DEFAULT_SEPARATORS, chunkSize);

        // 第2步：合并过小的块
        List<String> mergedChunks = mergeSmallChunks(rawChunks, chunkSize);

        // 第3步：添加重叠区域
        List<String> overlappedChunks = addOverlap(mergedChunks, overlap);

        // 第4步：提取章节标题，组装最终结果
        List<DocumentChunk> result = new ArrayList<>();
        String currentChapter = "";

        for (int i = 0; i < overlappedChunks.size(); i++) {
            String chunkContent = overlappedChunks.get(i).trim();
            if (chunkContent.isEmpty()) continue;

            // 检测章节标题
            if (chunkContent.startsWith("## ")) {
                currentChapter = chunkContent.substring(3).split("\n")[0].trim();
            }

            String chunkId = docId + "-chunk-" + i;
            Map<String, String> metadata = new LinkedHashMap<>();
            metadata.put("doc_id", docId);
            metadata.put("source", source);
            metadata.put("chapter", currentChapter);
            metadata.put("chunk_size", String.valueOf(chunkContent.length()));

            result.add(new DocumentChunk(chunkId, chunkContent, source, currentChapter,
                    i, 0, metadata));
        }

        // 更新totalChunks
        List<DocumentChunk> finalResult = new ArrayList<>();
        for (DocumentChunk chunk : result) {
            finalResult.add(new DocumentChunk(chunk.chunkId(), chunk.content(), chunk.source(),
                    chunk.chapter(), chunk.chunkIndex(), result.size(), chunk.metadata()));
        }

        log.info("递归分块完成: docId={}, chunkSize={}, overlap={}, 总块数={}",
                docId, chunkSize, overlap, finalResult.size());
        return finalResult;
    }

    /**
     * 递归分割核心逻辑
     *
     * 从最大的分隔符开始尝试，如果切出来的块还是太大，就用下一级分隔符继续切
     *
     * @param text 要分割的文本
     * @param separators 分隔符数组（从大到小）
     * @param maxSize 每块最大字符数
     * @return 分割后的文本块列表
     */
    private List<String> recursiveSplit(String text, String[] separators, int maxSize) {
        // 如果文本已经够小，直接返回
        if (text.length() <= maxSize) {
            return new ArrayList<>(List.of(text));
        }

        // 找到当前可用的分隔符
        String currentSeparator = null;
        int separatorIndex = 0;
        for (int i = 0; i < separators.length; i++) {
            if (text.contains(separators[i].replace("\\n", "\n"))) {
                currentSeparator = separators[i].replace("\\n", "\n");
                separatorIndex = i;
                break;
            }
        }

        // 如果没有可用分隔符，强制按字符截断
        if (currentSeparator == null) {
            return forceSplit(text, maxSize);
        }

        // 用当前分隔符分割
        String[] parts = text.split(escapeRegex(currentSeparator), -1);
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        for (String part : parts) {
            // 如果单个part就超过maxSize，递归处理
            if (part.length() > maxSize) {
                // 先把已累积的内容加入结果
                if (current.length() > 0) {
                    result.add(current.toString().trim());
                    current = new StringBuilder();
                }
                // 递归：用更小的分隔符处理这个大块
                String[] subSeparators = Arrays.copyOfRange(separators, separatorIndex + 1, separators.length);
                result.addAll(recursiveSplit(part, subSeparators, maxSize));
            } else if (current.length() + part.length() + currentSeparator.length() > maxSize) {
                // 累积的内容 + 新内容 超过maxSize，先保存已累积的
                if (current.length() > 0) {
                    result.add(current.toString().trim());
                }
                current = new StringBuilder(part);
            } else {
                // 继续累积
                if (current.length() > 0) {
                    current.append(currentSeparator);
                }
                current.append(part);
            }
        }

        // 最后剩余的内容
        if (current.length() > 0) {
            result.add(current.toString().trim());
        }

        return result;
    }

    /**
     * 合并过小的块（避免碎片化）
     *
     * 如果一个块太短（<maxSize*0.3），和下一个块合并
     */
    private List<String> mergeSmallChunks(List<String> chunks, int maxSize) {
        int minSize = (int) (maxSize * 0.3);  // 最小块大小 = 目标大小的30%
        List<String> merged = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();

        for (String chunk : chunks) {
            if (buffer.length() + chunk.length() < minSize) {
                // 太小，继续累积
                if (buffer.length() > 0) buffer.append("\n\n");
                buffer.append(chunk);
            } else {
                // 够大了，保存已累积的，开始新的
                if (buffer.length() > 0) {
                    merged.add(buffer.toString());
                }
                buffer = new StringBuilder(chunk);
            }
        }
        if (buffer.length() > 0) {
            merged.add(buffer.toString());
        }

        return merged;
    }

    /**
     * 添加重叠区域
     *
     * 从每个块的末尾取overlap个字符，加到下一个块的开头
     * 这样搜索时，边界处的信息不会丢失
     */
    private List<String> addOverlap(List<String> chunks, int overlap) {
        if (overlap <= 0 || chunks.size() <= 1) return chunks;

        List<String> result = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            StringBuilder chunk = new StringBuilder();

            // 从前一个块的末尾取overlap个字符
            if (i > 0) {
                String prev = chunks.get(i - 1);
                int overlapStart = Math.max(0, prev.length() - overlap);
                chunk.append(prev.substring(overlapStart));
                chunk.append(" ");
            }

            chunk.append(chunks.get(i));
            result.add(chunk.toString());
        }

        return result;
    }

    /**
     * 强制按字符截断（最后的兜底方案）
     */
    private List<String> forceSplit(String text, int maxSize) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < text.length(); i += maxSize) {
            int end = Math.min(i + maxSize, text.length());
            result.add(text.substring(i, end));
        }
        return result;
    }

    /**
     * 转义正则特殊字符
     */
    private String escapeRegex(String separator) {
        return java.util.regex.Pattern.quote(separator);
    }

    // ============================================================
    // 保留原有策略（兼容旧代码）
    // ============================================================

    /**
     * 按段落切片（简单策略，兼容旧代码）
     */
    public List<DocumentChunk> chunkByParagraph(String docId, String content, String source) {
        return chunkRecursive(docId, content, source, 500, 50);
    }

    /**
     * 按固定长度切片（简单策略，兼容旧代码）
     */
    public List<DocumentChunk> chunkByFixedSize(String docId, String content, String source,
                                                 int chunkSize, int overlap) {
        List<DocumentChunk> chunks = new ArrayList<>();
        int totalLength = content.length();
        int index = 0;
        int chunkIndex = 0;

        while (index < totalLength) {
            int end = Math.min(index + chunkSize, totalLength);
            String chunkContent = content.substring(index, end).trim();

            if (!chunkContent.isEmpty()) {
                String chunkId = docId + "-chunk-" + chunkIndex;
                Map<String, String> metadata = new LinkedHashMap<>();
                metadata.put("doc_id", docId);
                metadata.put("source", source);
                metadata.put("start_pos", String.valueOf(index));
                metadata.put("end_pos", String.valueOf(end));

                chunks.add(new DocumentChunk(chunkId, chunkContent, source, "",
                        chunkIndex, 0, metadata));
                chunkIndex++;
            }
            index += chunkSize - overlap;
        }

        List<DocumentChunk> result = new ArrayList<>();
        for (DocumentChunk chunk : chunks) {
            result.add(new DocumentChunk(chunk.chunkId(), chunk.content(), chunk.source(),
                    chunk.chapter(), chunk.chunkIndex(), chunks.size(), chunk.metadata()));
        }

        log.info("按固定长度切片完成: docId={}, chunkSize={}, 总块数={}", docId, chunkSize, result.size());
        return result;
    }
}
