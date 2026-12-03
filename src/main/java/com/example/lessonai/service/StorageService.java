package com.example.lessonai.service;

import com.example.lessonai.common.BizException;
import com.example.lessonai.common.ErrorCode;
import com.example.lessonai.config.StorageProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 本地文件存储。目录结构：{root}/yyyyMM/{uuid}.{ext}
 * 用 UUID 落盘，避免中文名、重名、路径穿越三类问题。
 */
@Service
public class StorageService {

    private static final Logger log = LoggerFactory.getLogger(StorageService.class);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    private final Path root;

    public StorageService(StorageProperties properties) {
        this.root = properties.rootPath();
    }

    @PostConstruct
    void init() {
        try {
            Files.createDirectories(root);
            log.info("文件存储根目录: {}", root);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建存储目录: " + root, e);
        }
    }

    /**
     * @return 相对路径，例如 202612/9f3c...c1.pdf
     */
    public String store(MultipartFile file, String extension) {
        String month = MONTH.format(LocalDate.now());
        Path dir = root.resolve(month);
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + extension;
        try {
            Files.createDirectories(dir);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, dir.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.error("保存文件失败", e);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "文件保存失败");
        }
        return month + "/" + fileName;
    }

    /**
     * 把相对路径还原成物理路径，并校验不会逃出根目录。
     */
    public Path resolve(String relativePath) {
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的文件路径");
        }
        return target;
    }
}
