package com.example.lessonai.repository;

import com.example.lessonai.entity.FileStatus;
import com.example.lessonai.entity.LessonFile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;

public interface LessonFileRepository extends JpaRepository<LessonFile, Long> {

    Page<LessonFile> findByStatus(FileStatus status, Pageable pageable);

    /**
     * 状态 CAS 更新：只有当前状态在允许集合里才改成 PARSING。
     * 返回受影响行数，0 表示被别人抢先或状态不允许，调用方据此返回 409。
     * 这一句同时解决了并发重复解析问题，不需要额外加锁。
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update LessonFile f set f.status = :toStatus, f.updatedAt = :now "
            + "where f.id = :id and f.status in :fromStatuses")
    int updateStatusIfCurrentIn(@Param("id") Long id,
                                @Param("toStatus") FileStatus toStatus,
                                @Param("fromStatuses") Collection<FileStatus> fromStatuses,
                                @Param("now") LocalDateTime now);
}
