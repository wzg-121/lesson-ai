package com.example.lessonai.common;

/**
 * 业务错误码。code = 0 表示成功；非 0 为业务错误。
 * HTTP 状态码与 code 分开：HTTP 表达协议层语义，code 表达业务语义。
 */
public enum ErrorCode {

    OK(0, "ok", 200),

    BAD_REQUEST(40000, "请求参数错误", 400),
    FILE_TYPE_NOT_SUPPORTED(40001, "文件格式不支持，仅允许 PDF、DOC、DOCX", 400),
    FILE_TOO_LARGE(40002, "文件超过 50MB 上限", 400),
    FILE_EMPTY(40003, "文件内容为空", 400),

    FILE_NOT_FOUND(40401, "文件不存在", 404),

    STATUS_NOT_ALLOWED(40901, "当前状态不允许解析，请查询状态后重试", 409),

    PARSE_FAILED(50001, "解析失败", 500),
    INTERNAL_ERROR(50000, "服务器内部错误", 500);

    private final int code;
    private final String message;
    private final int httpStatus;

    ErrorCode(int code, String message, int httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
