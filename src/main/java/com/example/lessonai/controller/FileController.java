package com.example.lessonai.controller;

import com.example.lessonai.common.ApiResponse;
import com.example.lessonai.dto.FileDetail;
import com.example.lessonai.dto.PageView;
import com.example.lessonai.dto.ParseResultView;
import com.example.lessonai.dto.ParseTriggerView;
import com.example.lessonai.dto.StatusView;
import com.example.lessonai.dto.UploadResult;
import com.example.lessonai.entity.LessonFile;
import com.example.lessonai.service.FileService;
import com.example.lessonai.service.ParseService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final FileService fileService;
    private final ParseService parseService;

    public FileController(FileService fileService, ParseService parseService) {
        this.fileService = fileService;
        this.parseService = parseService;
    }

    /**
     * 上传教案文件。multipart/form-data，字段名 file；uploader 可选。
     * 当前版本没有登录模块，uploader 由请求方传入，后续接入鉴权后改为从会话取。
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<UploadResult> upload(@RequestPart("file") MultipartFile file,
                                            @RequestParam(value = "uploader", required = false) String uploader) {
        return ApiResponse.ok(fileService.upload(file, uploader));
    }

    @GetMapping
    public ApiResponse<PageView<FileDetail>> list(@RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size,
                                                  @RequestParam(required = false) String status) {
        return ApiResponse.ok(fileService.page(page, size, status));
    }

    @GetMapping("/{id}")
    public ApiResponse<FileDetail> detail(@PathVariable Long id) {
        return ApiResponse.ok(fileService.detail(id));
    }

    @GetMapping("/{id}/status")
    public ApiResponse<StatusView> status(@PathVariable Long id) {
        LessonFile file = fileService.getOrThrow(id);
        return ApiResponse.ok(StatusView.from(file));
    }

    /**
     * 触发解析：状态立即变为 PARSING，接口返回 202，真正的解析在异步线程里跑。
     */
    @PostMapping("/{id}/parse")
    public ResponseEntity<ApiResponse<ParseTriggerView>> parse(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.ok(parseService.trigger(id)));
    }

    @GetMapping("/{id}/parse-result")
    public ApiResponse<ParseResultView> parseResult(@PathVariable Long id) {
        return ApiResponse.ok(parseService.result(id));
    }
}
