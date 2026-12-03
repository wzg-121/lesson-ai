package com.example.lessonai.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mock 实现：不依赖任何外部 API，但结果由输入推导，不是写死的常量。
 *
 * <p>推导规则：
 * <ul>
 *   <li>年级：从文件名里匹配"三年级""初二"等字样，匹配不到给"未识别"</li>
 *   <li>学科：从文件名里匹配语文/数学/英语等，匹配不到给"综合"</li>
 *   <li>标题：去掉扩展名的文件名</li>
 *   <li>关键词：学科 + 年级 + 标题里长度 >= 2 的连续中文片段</li>
 *   <li>摘要：结合文件大小与学科生成，能反映"解析了什么"</li>
 *   <li>失败：文件名包含配置的失败关键字时抛异常，用来演示 FAILED 流程</li>
 * </ul>
 */
@Component
@ConditionalOnProperty(prefix = "lesson.ai", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockLessonParseProvider implements LessonParseProvider {

    private static final Logger log = LoggerFactory.getLogger(MockLessonParseProvider.class);

    private static final Pattern GRADE_PATTERN = Pattern.compile(
            "(一年级|二年级|三年级|四年级|五年级|六年级|七年级|八年级|九年级|初一|初二|初三|高一|高二|高三)");

    private static final Pattern SUBJECT_PATTERN = Pattern.compile(
            "(语文|数学|英语|物理|化学|生物|历史|地理|政治|道德与法治|科学|信息技术|音乐|美术|体育)");

    private static final Pattern CJK_TOKEN = Pattern.compile("[\\u4e00-\\u9fa5]{2,}");

    @Value("${lesson.ai.mock.min-delay-ms:800}")
    private long minDelayMs;

    @Value("${lesson.ai.mock.max-delay-ms:2000}")
    private long maxDelayMs;

    @Value("${lesson.ai.mock.fail-keyword:fail}")
    private String failKeyword;

    @Override
    public String name() {
        return "mock-v1";
    }

    @Override
    public boolean mock() {
        return true;
    }

    @Override
    public ParseOutcome parse(Path file, String originalName) throws Exception {
        simulateLatency();

        if (originalName != null && failKeyword != null && !failKeyword.isBlank()
                && originalName.toLowerCase().contains(failKeyword.toLowerCase())) {
            throw new IllegalStateException("mock 解析失败：文件名包含失败关键字 [" + failKeyword + "]，模拟模型无法识别教案内容");
        }

        String baseName = stripExtension(originalName);
        String grade = matchOrDefault(GRADE_PATTERN, baseName, "未识别");
        String subject = matchOrDefault(SUBJECT_PATTERN, baseName, "综合");

        long size = Files.size(file);
        String summary = "该教案文件约 " + Math.max(1, size / 1024) + " KB，学科为" + subject
                + "，适用" + grade + "。mock 解析器依据文件名与文件元信息推断上述字段，"
                + "接入真实模型后将改为从正文抽取教学目标与知识点。";

        return new ParseOutcome(
                baseName.isBlank() ? "未命名教案" : baseName,
                grade,
                subject,
                buildObjectives(subject, grade),
                buildKeywords(baseName, grade, subject),
                summary
        );
    }

    private List<String> buildObjectives(String subject, String grade) {
        List<String> objectives = new ArrayList<>();
        objectives.add("知识与技能：理解" + grade + subject + "本节课的核心概念与基本方法");
        objectives.add("过程与方法：通过案例与练习，掌握" + subject + "问题的分析与求解步骤");
        objectives.add("情感态度：培养主动探究与规范表达的习惯");
        return objectives;
    }

    private List<String> buildKeywords(String baseName, String grade, String subject) {
        Set<String> keywords = new LinkedHashSet<>();
        keywords.add(subject);
        if (!"未识别".equals(grade)) {
            keywords.add(grade);
        }
        Matcher m = CJK_TOKEN.matcher(baseName);
        while (m.find() && keywords.size() < 6) {
            String token = m.group();
            if (!token.equals(subject) && !token.equals(grade)) {
                keywords.add(token);
            }
        }
        return new ArrayList<>(keywords);
    }

    private String matchOrDefault(Pattern pattern, String input, String defaultValue) {
        if (input == null) {
            return defaultValue;
        }
        Matcher matcher = pattern.matcher(input);
        return matcher.find() ? matcher.group(1) : defaultValue;
    }

    private String stripExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private void simulateLatency() throws InterruptedException {
        long low = Math.max(0, minDelayMs);
        long high = Math.max(low, maxDelayMs);
        long delay = high == low ? low : ThreadLocalRandom.current().nextLong(low, high);
        log.debug("mock provider 模拟解析耗时 {} ms", delay);
        Thread.sleep(delay);
    }
}
