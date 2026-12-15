package cn.gzhu.know.tabular;

import jakarta.validation.constraints.NotBlank;

public record TabularQueryRequest(@NotBlank(message = "question 不能为空") String question) {
}
