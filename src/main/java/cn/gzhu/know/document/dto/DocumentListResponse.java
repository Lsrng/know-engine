package cn.gzhu.know.document.dto;

import java.util.List;

public record DocumentListResponse(List<DocumentListItemResponse> items, long total, int page, int size) {
}
