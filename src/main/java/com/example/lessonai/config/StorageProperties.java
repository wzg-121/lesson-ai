package com.example.lessonai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.nio.file.Paths;

@ConfigurationProperties(prefix = "lesson.storage")
public class StorageProperties {

    /** 本地存储根目录，相对路径以进程工作目录为基准 */
    private String rootDir = "./storage";

    public String getRootDir() {
        return rootDir;
    }

    public void setRootDir(String rootDir) {
        this.rootDir = rootDir;
    }

    public Path rootPath() {
        return Paths.get(rootDir).toAbsolutePath().normalize();
    }
}
