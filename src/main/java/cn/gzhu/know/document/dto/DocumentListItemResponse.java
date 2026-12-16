package cn.gzhu.know.document.dto;

public record DocumentListItemResponse(
		long documentId,
		String originalFilename,
		String extension,
		String contentType,
		long sizeBytes,
		String status,
		String createdAt,
		String updatedAt) {
}
