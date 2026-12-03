package com.example.lessonai.service;

import com.example.lessonai.ai.LessonParseProvider;
import com.example.lessonai.ai.ParseOutcome;
import com.example.lessonai.config.AsyncConfig;
import com.example.lessonai.entity.FileStatus;
import com.example.lessonai.entity.LessonFile;
import com.example.lessonai.entity.LessonParseResult;
import com.example.lessonai.repository.LessonFileRepository;
import com.example.lessonai.repository.LessonParseResultRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.time.LocalDateTime;

/**
 * 异步解析执行器。单独成类有两个原因：
 * 1. @Async 靠代理生效，写在 Service 里被同类方法调用会静默退化成同步；
 * 2. 与 ParseService 分离，避免 Service 之间的循环依赖。
 *
 * <p>落库使用 TransactionTemplate 而不是 @Transactional：
 * 这里的方法是"被自己调用"的，注解代理同样不生效，用编程式事务才真的原子。
 */
@Component
public class ParseTaskExecutor {

    private static final Logger log = LoggerFactory.getLogger(ParseTaskExecutor.class);

    private final LessonFileRepository fileRepository;
    private final LessonParseResultRepository resultRepository;
    private final StorageService storageService;
    private final LessonParseProvider parseProvider;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public ParseTaskExecutor(LessonFileRepository fileRepository,
                             LessonParseResultRepository resultRepository,
                             StorageService storageService,
                             LessonParseProvider parseProvider,
                             ObjectMapper objectMapper,
                             PlatformTransactionManager transactionManager) {
        this.fileRepository = fileRepository;
        this.resultRepository = resultRepository;
        this.storageService = storageService;
        this.parseProvider = parseProvider;
        this.objectMapper = objectMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Async(AsyncConfig.PARSE_EXECUTOR)
    public void runAsync(Long fileId) {
        long start = System.currentTimeMillis();
        log.info("开始解析 fileId={} provider={}", fileId, parseProvider.name());

        LessonFile file = fileRepository.findById(fileId).orElse(null);
        if (file == null) {
            log.warn("解析任务找不到文件 fileId={}", fileId);
            return;
        }

        try {
            Path path = storageService.resolve(file.getStoredPath());
            ParseOutcome outcome = parseProvider.parse(path, file.getOriginalName());
            int costMs = (int) (System.currentTimeMillis() - start);
            persistSuccess(fileId, outcome, costMs);
            log.info("解析成功 fileId={} 耗时={}ms", fileId, costMs);
        } catch (Exception e) {
            int costMs = (int) (System.currentTimeMillis() - start);
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            persistFailure(fileId, reason, costMs);
            log.warn("解析失败 fileId={} 耗时={}ms 原因={}", fileId, costMs, reason);
        }
    }

    private void persistSuccess(Long fileId, ParseOutcome outcome, int costMs) {
        transactionTemplate.executeWithoutResult(status -> {
            LessonParseResult result = resultRepository.findByFileId(fileId)
                    .orElseGet(() -> {
                        LessonParseResult created = new LessonParseResult();
                        created.setFileId(fileId);
                        return created;
                    });
            result.setTitle(outcome.title());
            result.setGrade(outcome.grade());
            result.setSubject(outcome.subject());
            result.setObjectives(writeJson(outcome.objectives()));
            result.setKeywords(String.join(",", outcome.keywords()));
            result.setSummary(outcome.summary());
            result.setModelName(parseProvider.name());
            result.setIsMock(parseProvider.mock());
            result.setCostMs(costMs);
            result.setErrorMsg(null);
            resultRepository.save(result);

            LessonFile file = fileRepository.findById(fileId).orElseThrow();
            file.setStatus(FileStatus.SUCCESS);
            file.setUpdatedAt(LocalDateTime.now());
            fileRepository.save(file);
        });
    }

    private void persistFailure(Long fileId, String reason, int costMs) {
        transactionTemplate.executeWithoutResult(status -> {
            LessonParseResult result = resultRepository.findByFileId(fileId)
                    .orElseGet(() -> {
                        LessonParseResult created = new LessonParseResult();
                        created.setFileId(fileId);
                        return created;
                    });
            result.setErrorMsg(reason != null && reason.length() > 900 ? reason.substring(0, 900) : reason);
            result.setModelName(parseProvider.name());
            result.setIsMock(parseProvider.mock());
            result.setCostMs(costMs);
            resultRepository.save(result);

            LessonFile file = fileRepository.findById(fileId).orElseThrow();
            file.setStatus(FileStatus.FAILED);
            file.setUpdatedAt(LocalDateTime.now());
            fileRepository.save(file);
        });
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("序列化解析目标失败", e);
        }
    }
}
