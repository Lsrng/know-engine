package cn.gzhu.know.document.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import cn.gzhu.know.document.dto.DocumentListItemResponse;
import cn.gzhu.know.document.dto.DocumentListResponse;
import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.exception.InvalidRequestException;
import cn.gzhu.know.document.repository.DocumentRepository;

import org.springframework.stereotype.Service;

@Service
public class DocumentListService {

	static final int DEFAULT_PAGE = 1;

	static final int DEFAULT_SIZE = 20;

	static final int MAX_SIZE = 100;

	private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

	private final DocumentRepository repository;

	public DocumentListService(DocumentRepository repository) {
		this.repository = repository;
	}

	public DocumentListResponse list(int page, int size) {
		if (page < 1 || size < 1 || size > MAX_SIZE) {
			throw new InvalidRequestException("请求参数不合法");
		}
		long total = repository.countActive();
		long offset = (long) (page - 1) * size;
		List<Document> documents = offset >= total ? List.of() : repository.findActive(offset, size);
		List<DocumentListItemResponse> items = documents.stream().map(this::toItem).toList();
		return new DocumentListResponse(items, total, page, size);
	}

	private DocumentListItemResponse toItem(Document document) {
		return new DocumentListItemResponse(
				document.getId(),
				document.getOriginalFilename(),
				document.getExtension(),
				document.getContentType(),
				document.getSizeBytes(),
				document.getStatus(),
				formatTime(document.getCreatedAt()),
				formatTime(document.getUpdatedAt()));
	}

	private String formatTime(LocalDateTime time) {
		return time == null ? null : ISO_FORMATTER.format(time);
	}
}
