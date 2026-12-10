package cn.gzhu.know.chat;

import jakarta.validation.constraints.NotBlank;

public record ChatRequest(@NotBlank(message = "question 不能为空") String question) {
}
