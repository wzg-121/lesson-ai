package com.example.lessonai.service;

import com.example.lessonai.common.BizException;
import com.example.lessonai.common.ErrorCode;
import com.example.lessonai.dto.ParseResultView;
import com.example.lessonai.dto.ParseTriggerView;
import com.example.lessonai.entity.FileStatus;
import com.example.lessonai.entity.LessonFile;
import com.example.lessonai.entity.LessonParseResult;
import com.example.lessonai.repository.LessonFileRepository;
import com.example.lessonai.repository.LessonParseResultRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

@Service
public class ParseService {

    private static final Logger log = LoggerFactory.getLogger(ParseService.class);

    private final LessonFileRepository fileRepository;
    private final LessonParseResultRepository resultRepository;
    private final ParseTaskExecutor taskExecutor;
    private final ObjectMapper objectMapper;

    public ParseService(LessonFileRepository fileRepository,
                        LessonParseResultRepository resultRepository,
                        ParseTaskExecutor taskExecutor,
                        ObjectMapper objectMapper) {
        this.fileRepository = fileRepository;
        this.resultRepository = resultRepository;
        this.taskExecutor = taskExecutor;
        this.objectMapper = objectMapper;
    }

    /**
     * 触发解析。注意本方法不加 @Transactional：
     * 状态 CAS 由 Repository 上的单条 UPDATE 自带事务，提交后才派发异步任务，
     * 避免异步线程读不到已更新的状态、或与未提交事务争抢行锁。
     */
    public ParseTriggerView trigger(Long id) {
        LessonFile file = fileRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.FILE_NOT_FOUND, "文件不存在: id=" + id));

        if (file.getStatus() == FileStatus.PARSING) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "文件正在解析中，请勿重复提交");
        }
        if (file.getStatus() == FileStatus.SUCCESS) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "文件已解析成功，无需重复解析");
        }

        int updated = fileRepository.updateStatusIfCurrentIn(
                id, FileStatus.PARSING, List.of(FileStatus.PENDING, FileStatus.FAILED), LocalDateTime.now());
        if (updated == 0) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "当前状态不允许解析，请先查询 /api/files/" + id + "/status");
        }

        taskExecutor.runAsync(id);
        log.info("已派发解析任务 fileId={}", id);
        return new ParseTriggerView(id, FileStatus.PARSING.name(),
                "已提交解析任务，请轮询 GET /api/files/" + id + "/status");
    }

    public ParseResultView result(Long id) {
        LessonFile file = fileRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.FILE_NOT_FOUND, "文件不存在: id=" + id));

        switch (file.getStatus()) {
            case PENDING:
                return ParseResultView.pending(id, file.getStatus().name(),
                        "文件尚未解析，请先调用 POST /api/files/" + id + "/parse", file.getUpdatedAt());
            case PARSING:
                return ParseResultView.pending(id, file.getStatus().name(), "解析中，请稍后查询", file.getUpdatedAt());
            case FAILED:
                return resultRepository.findByFileId(id)
                        .map(r -> ParseResultView.failed(id,
                                r.getErrorMsg() == null ? "解析失败（未记录原因）" : r.getErrorMsg(),
                                r.getUpdatedAt() == null ? file.getUpdatedAt() : r.getUpdatedAt()))
                        .orElseGet(() -> ParseResultView.failed(id, "解析失败（未记录原因）", file.getUpdatedAt()));
            case SUCCESS:
            default:
                LessonParseResult r = resultRepository.findByFileId(id)
                        .orElseThrow(() -> new BizException(ErrorCode.PARSE_FAILED, "状态为成功但缺少解析结果记录"));
                return new ParseResultView(id, FileStatus.SUCCESS.name(), "解析成功",
                        r.getTitle(), r.getGrade(), r.getSubject(),
                        readStringList(r.getObjectives()), splitKeywords(r.getKeywords()),
                        r.getSummary(), r.getModelName(), r.getIsMock(), r.getCostMs(),
                        null, r.getUpdatedAt());
        }
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            log.warn("解析 objectives JSON 失败，按单条返回: {}", json);
            return List.of(json);
        }
    }

    private List<String> splitKeywords(String keywords) {
        if (keywords == null || keywords.isBlank()) {
            return List.of();
        }
        return Arrays.stream(keywords.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
