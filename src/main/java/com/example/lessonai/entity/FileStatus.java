package com.example.lessonai.entity;

/**
 * 文件生命周期：PENDING -> PARSING -> SUCCESS / FAILED
 * FAILED 允许再次触发解析，回到 PARSING。
 */
public enum FileStatus {
    PENDING,
    PARSING,
    SUCCESS,
    FAILED
}
