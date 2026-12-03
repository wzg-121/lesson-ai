package com.example.lessonai.ai;

import java.nio.file.Path;

/**
 * 教案解析能力抽象。
 *
 * <p>接入真实大模型时，新增一个实现类（例如 OpenAiLessonParseProvider），
 * 用 {@code lesson.ai.provider=openai} 切换即可，Service 层不需要改一行。
 */
public interface LessonParseProvider {

    /** 供应商标识，写入 lesson_parse_result.model_name */
    String name();

    /** 是否为 mock 实现，写入 lesson_parse_result.is_mock */
    boolean mock();

    /**
     * 解析教案文件。
     *
     * @param file         落盘后的物理文件
     * @param originalName 用户上传时的原始文件名，mock 模式用于推断年级、学科
     * @return 结构化结果
     * @throws Exception 解析失败时抛出，由调用方记录到 error_msg
     */
    ParseOutcome parse(Path file, String originalName) throws Exception;
}
