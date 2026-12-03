package com.example.lessonai.dto;

import com.example.lessonai.entity.LessonFile;

import java.time.LocalDateTime;

public record FileDetail(Long id,
                         String originalName,
                         String fileType,
                         Long fileSize,
                         String uploader,
                         String status,
                         LocalDateTime createdAt,
                         LocalDateTime updatedAt) {

    public static FileDetail from(LessonFile f) {
        return new FileDetail(f.getId(), f.getOriginalName(), f.getFileType(), f.getFileSize(),
                f.getUploader(), f.getStatus().name(), f.getCreatedAt(), f.getUpdatedAt());
    }
}
