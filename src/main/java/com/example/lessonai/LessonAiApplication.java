package com.example.lessonai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class LessonAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(LessonAiApplication.class, args);
    }
}
