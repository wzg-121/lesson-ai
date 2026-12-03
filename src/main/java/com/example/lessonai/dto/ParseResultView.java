package com.example.lessonai.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 解析结果视图。同一个结构覆盖三种场景，避免前端拿三种 DTO：
 * - PENDING / PARSING：只有 fileId、status、message
 * - FAILED：多出 errorMsg
 * - SUCCESS：多出业务字段（标题、年级学科、目标、关键词、摘要、模型信息）
 */
public record ParseResultView(Long fileId,
                              String status,
                              String message,
                              String title,
                              String grade,
                              String subject,
                              List<String> objectives,
                              List<String> keywords,
                              String summary,
                              String modelName,
                              Boolean mock,
                              Integer costMs,
                              String errorMsg,
                              LocalDateTime updatedAt) {

    public static ParseResultView pending(Long fileId, String status, String message, LocalDateTime updatedAt) {
        return new ParseResultView(fileId, status, message, null, null, null,
                null, null, null, null, null, null, null, updatedAt);
    }

    public static ParseResultView failed(Long fileId, String errorMsg, LocalDateTime updatedAt) {
        return new ParseResultView(fileId, "FAILED", "解析失败", null, null, null,
                null, null, null, null, null, null, errorMsg, updatedAt);
    }
}
