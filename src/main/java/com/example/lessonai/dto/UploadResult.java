package com.example.lessonai.dto;

import com.example.lessonai.entity.LessonFile;

import java.time.LocalDateTime;

public record UploadResult(Long fileId,
                           String originalName,
                           String fileType,
                           Long fileSize,
                           String uploader,
                           String status,
                           LocalDateTime createdAt) {

    public static UploadResult from(LessonFile f) {
        return new UploadResult(f.getId(), f.getOriginalName(), f.getFileType(), f.getFileSize(),
                f.getUploader(), f.getStatus().name(), f.getCreatedAt());
    }
}
