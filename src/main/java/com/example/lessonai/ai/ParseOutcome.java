package com.example.lessonai.ai;

import java.util.List;

/**
 * 解析产出的结构化结果，与存储层解耦：
 * provider 只负责"从文件里提取信息"，怎么落库由 ParseService 决定。
 */
public record ParseOutcome(String title,
                           String grade,
                           String subject,
                           List<String> objectives,
                           List<String> keywords,
                           String summary) {
}
