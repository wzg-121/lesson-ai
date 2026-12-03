package com.example.lessonai.dto;

import com.example.lessonai.entity.LessonFile;

import java.time.LocalDateTime;

public record StatusView(Long id,
                         String status,
                         LocalDateTime updatedAt) {

    public static StatusView from(LessonFile f) {
        return new StatusView(f.getId(), f.getStatus().name(), f.getUpdatedAt());
    }
}
