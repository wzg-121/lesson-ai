package com.example.lessonai.repository;

import com.example.lessonai.entity.LessonParseResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LessonParseResultRepository extends JpaRepository<LessonParseResult, Long> {

    Optional<LessonParseResult> findByFileId(Long fileId);
}
