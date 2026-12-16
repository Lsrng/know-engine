package cn.gzhu.know.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import cn.gzhu.know.conversion.async.ConversionTaskDispatcher;
import cn.gzhu.know.document.dto.DocumentUploadResponse;
import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.entity.DocumentStatus;
import cn.gzhu.know.document.exception.DocumentUploadException;
import cn.gzhu.know.document.repository.DocumentRepository;
import cn.gzhu.know.document.storage.ObjectStorage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentUploadService {

	private static final Logger log = LoggerFactory.getLogger(DocumentUploadService.class);

	static final long MAX_FILE_SIZE = 50L * 1024 * 1024;

	private static final int MAX_OBJECT_KEY_ATTEMPTS = 3;

	private static final Map<String, String> MIME_BY_EXTENSION = Map.of(
			"pdf", "application/pdf",
			"doc", "application/msword",
			"docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
			"xls", "application/vnd.ms-excel",
			"xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
			"txt", "text/plain",
			"md", "text/markdown");

	private final ObjectStorage storage;
	private final DocumentRepository repository;
	private final ConversionTaskDispatcher conversionTaskDispatcher;
	private final String bucket;

	public DocumentUploadService(ObjectStorage storage, DocumentRepository repository,
			ConversionTaskDispatcher conversionTaskDispatcher, @Value("${minio.bucket}") String bucket) {
		this.storage = storage;
		this.repository = repository;
		this.conversionTaskDispatcher = conversionTaskDispatcher;
		this.bucket = bucket;
	}

	public DocumentUploadResponse upload(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new DocumentUploadException(DocumentUploadException.Reason.MISSING_FILE, "请选择文件");
		}
		if (file.getSize() > MAX_FILE_SIZE) {
			throw new DocumentUploadException(DocumentUploadException.Reason.TOO_LARGE, "文件超过 50MB 上限");
		}

		String basename = baseName(file.getOriginalFilename());
		String extension = extension(basename);
		String contentType = contentType(file.getContentType(), extension);
		precheckContent(file, extension);
		String sanitizedName = sanitizedName(basename, extension);
		String objectKey = reserveObjectKey(sanitizedName);

		try (InputStream input = file.getInputStream()) {
			storage.put(bucket, objectKey, input, file.getSize(), contentType);
		}
		catch (RuntimeException ex) {
			if (ex instanceof DocumentUploadException documentUploadException) {
				throw documentUploadException;
			}
			log.warn("原件写入对象存储失败: {}", ex.getClass().getSimpleName());
			throw storageFailure();
		}
		catch (Exception ex) {
			log.warn("读取上传文件失败: {}", ex.getClass().getSimpleName());
			throw storageFailure();
		}

		Document document = new Document();
		document.setOriginalFilename(file.getOriginalFilename());
		document.setObjectKey(objectKey);
		document.setContentType(contentType);
		document.setExtension(extension);
		document.setSizeBytes(file.getSize());
		document.setStatus(DocumentStatus.UPLOADED.name());
		LocalDateTime now = LocalDateTime.now();
		document.setCreatedAt(now);
		document.setUpdatedAt(now);

		try {
			repository.save(document);
		}
		catch (RuntimeException ex) {
			log.warn("文档元数据写入失败: {}", ex.getClass().getSimpleName());
			boolean recordRemoved = false;
			try {
				repository.deleteByObjectKey(objectKey);
				recordRemoved = true;
			}
			catch (RuntimeException cleanupEx) {
				log.error("补偿删除文档记录失败: {}", cleanupEx.getClass().getSimpleName());
			}
			if (recordRemoved) {
				try {
					storage.delete(bucket, objectKey);
				}
				catch (RuntimeException cleanupEx) {
					log.error("补偿删除对象失败: {}", cleanupEx.getClass().getSimpleName());
				}
			}
			throw storageFailure();
		}

		long id = document.getId();
		conversionTaskDispatcher.dispatch(id);

		return new DocumentUploadResponse(id, DocumentStatus.UPLOADED.name());
	}

	private void precheckContent(MultipartFile file, String extension) {
		byte[] sample;
		try (InputStream input = file.getInputStream()) {
			sample = input.readNBytes(ContentPrecheck.SAMPLE_LIMIT);
		}
		catch (IOException ex) {
			log.warn("读取上传文件失败: {}", ex.getClass().getSimpleName());
			throw storageFailure();
		}
		if (!ContentPrecheck.matchesExtension(extension, sample)) {
			log.warn("文件内容预检失败: extension={}", extension);
			throw new DocumentUploadException(DocumentUploadException.Reason.INVALID_FORMAT,
					"文件内容与扩展名不一致");
		}
	}

	private String reserveObjectKey(String sanitizedName) {
		for (int attempt = 1; attempt <= MAX_OBJECT_KEY_ATTEMPTS; attempt++) {
			String objectKey = "documents/" + UUID.randomUUID() + "/" + sanitizedName;
			try {
				if (!storage.exists(bucket, objectKey)) {
					return objectKey;
				}
			}
			catch (RuntimeException ex) {
				log.warn("对象键存在性检查失败: {}", ex.getClass().getSimpleName());
				throw storageFailure();
			}
			log.warn("对象键已存在，重新生成: attempt={}", attempt);
		}
		log.error("对象键重试次数耗尽: attempts={}", MAX_OBJECT_KEY_ATTEMPTS);
		throw storageFailure();
	}

	private String baseName(String originalFilename) {
		if (originalFilename == null || originalFilename.isBlank()) {
			throw invalidFormat();
		}
		String normalized = originalFilename.replace('\\', '/');
		String name = normalized.substring(normalized.lastIndexOf('/') + 1).trim();
		if (name.isEmpty() || name.equals(".") || name.equals("..")) {
			throw invalidFormat();
		}
		return name;
	}

	private String extension(String basename) {
		int dot = basename.lastIndexOf('.');
		if (dot <= 0 || dot == basename.length() - 1) {
			throw invalidFormat();
		}
		String extension = basename.substring(dot + 1).toLowerCase(Locale.ROOT);
		if (!MIME_BY_EXTENSION.containsKey(extension)) {
			throw invalidFormat();
		}
		return extension;
	}

	private String contentType(String rawContentType, String extension) {
		if (rawContentType == null || rawContentType.isBlank()) {
			throw invalidFormat();
		}
		String actual = rawContentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
		String expected = MIME_BY_EXTENSION.get(extension);
		if (!expected.equals(actual)) {
			throw new DocumentUploadException(DocumentUploadException.Reason.INVALID_FORMAT,
					"文件扩展名与 Content-Type 不一致");
		}
		return expected;
	}

	private String sanitizedName(String basename, String extension) {
		StringBuilder cleaned = new StringBuilder();
		for (char c : basename.toCharArray()) {
			if (Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == '_') {
				cleaned.append(c);
			}
			else {
				cleaned.append('_');
			}
		}
		while (cleaned.length() > 0 && cleaned.charAt(0) == '.') {
			cleaned.deleteCharAt(0);
		}
		if (cleaned.length() == 0 || cleaned.chars().allMatch(c -> c == '.')) {
			return "document." + extension;
		}
		return cleaned.toString();
	}

	private DocumentUploadException invalidFormat() {
		return new DocumentUploadException(DocumentUploadException.Reason.INVALID_FORMAT, "不支持的文件格式");
	}

	private DocumentUploadException storageFailure() {
		return new DocumentUploadException(DocumentUploadException.Reason.STORAGE_FAILURE,
				"文档上传失败，请稍后重试");
	}
}
