package com.example.lessonai.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 解析线程池。
 * 不共用 Spring 默认的 SimpleAsyncTaskExecutor，避免每次解析都新建线程、
 * 也避免无上限并发把数据库连接池打满。
 */
@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class AsyncConfig {

    public static final String PARSE_EXECUTOR = "parseExecutor";

    @Bean(name = PARSE_EXECUTOR)
    public Executor parseExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(100);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("lesson-parse-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
