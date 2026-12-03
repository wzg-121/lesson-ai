package com.example.lessonai.dto;

import java.time.LocalDateTime;
import java.util.List;

public record PageView<T>(int page,
                          int size,
                          long total,
                          List<T> items) {
}
