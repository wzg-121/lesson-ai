package com.example.lessonai.service;

import com.example.lessonai.common.BizException;
import com.example.lessonai.common.ErrorCode;
import com.example.lessonai.dto.FileDetail;
import com.example.lessonai.dto.PageView;
import com.example.lessonai.dto.UploadResult;
import com.example.lessonai.entity.FileStatus;
import com.example.lessonai.entity.LessonFile;
import com.example.lessonai.repository.LessonFileRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class FileService {

    private static final Logger log = LoggerFactory.getLogger(FileService.class);

    /** 单文件上限 50MB，与 spring.servlet.multipart.max-file-size 保持一致 */
    public static final long MAX_FILE_SIZE = 50L * 1024 * 1024;

    /** 扩展名 -> 文件头，用于拦住"改后缀"的文件 */
    private static final Map<String, byte[]> MAGIC_NUMBERS = Map.of(
            "pdf", new byte[]{0x25, 0x50, 0x44, 0x46},
            "doc", new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0},
            "docx", new byte[]{0x50, 0x4B, 0x03, 0x04}
    );

    private final LessonFileRepository fileRepository;
    private final StorageService storageService;

    public FileService(LessonFileRepository fileRepository, StorageService storageService) {
        this.fileRepository = fileRepository;
        this.storageService = storageService;
    }

    public UploadResult upload(MultipartFile file, String uploader) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.FILE_EMPTY);
        }
        String originalName = file.getOriginalFilename();
        if (originalName == null || originalName.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "缺少原始文件名");
        }

        String extension = extensionOf(originalName);
        if (!MAGIC_NUMBERS.containsKey(extension)) {
            throw new BizException(ErrorCode.FILE_TYPE_NOT_SUPPORTED,
                    "文件格式不受支持：" + (extension.isEmpty() ? "未识别到扩展名" : "." + extension)
                            + "。当前仅接收 PDF、DOC、DOCX 三种格式，请转换后重新上传");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BizException(ErrorCode.FILE_TOO_LARGE,
                    "文件大小 " + (file.getSize() / 1024 / 1024) + "MB，超过 50MB 上限");
        }
        verifyMagicNumber(file, extension);

        String relativePath = storageService.store(file, extension);

        LessonFile entity = new LessonFile();
        entity.setOriginalName(originalName);
        entity.setStoredPath(relativePath);
        entity.setFileType(extension.toUpperCase(Locale.ROOT));
        entity.setFileSize(file.getSize());
        entity.setUploader(uploader == null || uploader.isBlank() ? "anonymous" : uploader.trim());
        entity.setStatus(FileStatus.PENDING);

        LessonFile saved = fileRepository.save(entity);
        log.info("文件上传成功 id={} name={} type={} size={} path={}",
                saved.getId(), saved.getOriginalName(), saved.getFileType(), saved.getFileSize(), relativePath);
        return UploadResult.from(saved);
    }

    public PageView<FileDetail> page(int page, int size, String status) {
        if (page < 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "page 不能小于 0");
        }
        if (size <= 0 || size > 100) {
            throw new BizException(ErrorCode.BAD_REQUEST, "size 取值范围 1-100");
        }
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));

        Page<LessonFile> result;
        if (status == null || status.isBlank()) {
            result = fileRepository.findAll(pageable);
        } else {
            FileStatus parsed;
            try {
                parsed = FileStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BizException(ErrorCode.BAD_REQUEST, "未知状态: " + status);
            }
            result = fileRepository.findByStatus(parsed, pageable);
        }

        List<FileDetail> items = result.getContent().stream().map(FileDetail::from).toList();
        return new PageView<>(result.getNumber(), result.getSize(), result.getTotalElements(), items);
    }

    public LessonFile getOrThrow(Long id) {
        return fileRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.FILE_NOT_FOUND, "文件不存在: id=" + id));
    }

    public FileDetail detail(Long id) {
        return FileDetail.from(getOrThrow(id));
    }

    private String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * 只读前 8 个字节做文件头校验。
     * PDF 的 %PDF、DOC 的 OLE 头、DOCX 的 ZIP 头各取前 4 字节即可判定。
     */
    private void verifyMagicNumber(MultipartFile file, String extension) {
        byte[] expected = MAGIC_NUMBERS.get(extension);
        byte[] head = new byte[expected.length];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.readNBytes(head, 0, head.length);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "读取文件失败");
        }
        if (read < head.length) {
            throw new BizException(ErrorCode.FILE_TYPE_NOT_SUPPORTED, "文件内容为空或已损坏");
        }
        for (int i = 0; i < head.length; i++) {
            if (head[i] != expected[i]) {
                throw new BizException(ErrorCode.FILE_TYPE_NOT_SUPPORTED,
                        "文件内容与扩展名 ." + extension + " 不匹配，可能被改过后缀");
            }
        }
    }
}
