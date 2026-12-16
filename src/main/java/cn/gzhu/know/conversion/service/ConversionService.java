package cn.gzhu.know.conversion.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import cn.gzhu.know.conversion.engine.ConversionAsset;
import cn.gzhu.know.conversion.engine.ConversionFailureException;
import cn.gzhu.know.conversion.engine.ConversionRequest;
import cn.gzhu.know.conversion.engine.ConversionResult;
import cn.gzhu.know.conversion.engine.DocumentConverter;
import cn.gzhu.know.conversion.engine.ExcelConverter;
import cn.gzhu.know.conversion.event.DocumentConvertedEvent;
import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.entity.DocumentStatus;
import cn.gzhu.know.document.repository.DocumentRepository;
import cn.gzhu.know.document.storage.ObjectStorage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
public class ConversionService {

	private static final Logger log = LoggerFactory.getLogger(ConversionService.class);

	private static final Set<String> PASSTHROUGH_EXTENSIONS = Set.of("md", "txt");

	private static final Set<String> EXCEL_EXTENSIONS = Set.of("xls", "xlsx");

	private final ObjectStorage storage;
	private final DocumentRepository repository;
	private final DocumentConverter converter;
	private final ExcelConverter excelConverter;
	private final ApplicationEventPublisher events;
	private final String bucket;

	public ConversionService(ObjectStorage storage, DocumentRepository repository, DocumentConverter converter,
			ExcelConverter excelConverter, ApplicationEventPublisher events, @Value("${minio.bucket}") String bucket) {
		this.storage = storage;
		this.repository = repository;
		this.converter = converter;
		this.excelConverter = excelConverter;
		this.events = events;
		this.bucket = bucket;
	}

	public void convert(long documentId) {
		Document document = repository.findById(documentId).orElse(null);
		if (document == null) {
			log.warn("文档转换找不到元数据: documentId={}", documentId);
			return;
		}
		String extension = document.getExtension();
		try {
			if (PASSTHROUGH_EXTENSIONS.contains(extension)) {
				markConverted(document, document.getObjectKey());
				return;
			}
			if (EXCEL_EXTENSIONS.contains(extension)) {
				convertExcel(document, extension);
				return;
			}
			byte[] original = readOriginal(document);
			ConversionResult result = converter.convert(new ConversionRequest(document.getId(),
					document.getOriginalFilename(), extension, original));
			String baseKey = "converted/" + documentId + "/";
			// 先落附属文件再落 Markdown：Markdown 一旦可见，它引用的图片必须已经在存储里。
			writeAssets(baseKey, documentId, result.assets());
			writeMarkdown(document, baseKey + filenameOf(document.getObjectKey()) + ".md", result.markdown());
		}
		catch (Exception ex) {
			log.error("文档转换失败: documentId={}, extension={}, reason={}, detail={}", documentId, extension,
					reasonOf(ex), detailOf(ex));
		}
	}

	private void convertExcel(Document document, String extension) {
		byte[] original = readOriginal(document);
		ConversionResult result = excelConverter.convert(new ConversionRequest(document.getId(),
				document.getOriginalFilename(), extension, original)).orElse(null);
		if (result == null) {
			return;
		}
		String baseKey = "converted/" + document.getId() + "/";
		writeAssets(baseKey, document.getId(), result.assets());
		writeMarkdown(document, baseKey + "excel.md", result.markdown());
	}

	private byte[] readOriginal(Document document) {
		try (InputStream input = storage.get(bucket, document.getObjectKey())) {
			return input.readAllBytes();
		}
		catch (IOException ex) {
			throw new IllegalStateException("cannot read original", ex);
		}
	}

	private void writeMarkdown(Document document, String markdownKey, byte[] markdown) {
		storage.put(bucket, markdownKey, new ByteArrayInputStream(markdown), markdown.length, "text/markdown");
		markConverted(document, markdownKey);
	}

	private String detailOf(Throwable ex) {
		Throwable current = ex;
		while (current != null) {
			if (current instanceof ConversionFailureException failure) {
				return failure.getDetail();
			}
			current = current.getCause();
		}
		return "";
	}

	private void writeAssets(String baseKey, long documentId, List<ConversionAsset> assets) {
		Map<String, byte[]> written = new HashMap<>();
		for (ConversionAsset asset : assets) {
			byte[] previous = written.put(asset.name(), asset.bytes());
			if (previous != null && !Arrays.equals(previous, asset.bytes())) {
				log.warn("转换产物图片同名不同内容，已覆盖: documentId={}, asset={}", documentId, asset.name());
			}
			storage.put(bucket, baseKey + asset.name(), new ByteArrayInputStream(asset.bytes()), asset.bytes().length,
					contentTypeOf(asset.name()));
		}
	}

	private String contentTypeOf(String name) {
		String lower = name.toLowerCase(Locale.ROOT);
		if (lower.endsWith(".png")) {
			return "image/png";
		}
		if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
			return "image/jpeg";
		}
		if (lower.endsWith(".webp")) {
			return "image/webp";
		}
		if (lower.endsWith(".gif")) {
			return "image/gif";
		}
		if (lower.endsWith(".bmp")) {
			return "image/bmp";
		}
		if (lower.endsWith(".svg")) {
			return "image/svg+xml";
		}
		return "application/octet-stream";
	}

	private String reasonOf(Throwable ex) {
		Throwable current = ex;
		while (current != null) {
			if (current instanceof ConversionFailureException failure) {
				return failure.getReason().name();
			}
			current = current.getCause();
		}
		return ex.getClass().getSimpleName();
	}

	private void markConverted(Document document, String convertedObjectKey) {
		document.setConvertedObjectKey(convertedObjectKey);
		document.setStatus(DocumentStatus.CONVERTED.name());
		document.setUpdatedAt(LocalDateTime.now());
		repository.update(document);
		events.publishEvent(new DocumentConvertedEvent(document.getId()));
	}

	private String filenameOf(String objectKey) {
		return objectKey.substring(objectKey.lastIndexOf('/') + 1);
	}
}
