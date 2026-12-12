package cn.gzhu.know.conversion;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Set;

import cn.gzhu.know.document.Document;
import cn.gzhu.know.document.DocumentRepository;
import cn.gzhu.know.document.DocumentStatus;
import cn.gzhu.know.document.ObjectStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ConversionService {

	private static final Logger log = LoggerFactory.getLogger(ConversionService.class);

	private static final Set<String> PASSTHROUGH_EXTENSIONS = Set.of("md", "txt");
	private static final Set<String> SKIPPED_EXTENSIONS = Set.of("xls", "xlsx");

	private final ObjectStorage storage;
	private final DocumentRepository repository;
	private final DocumentConverter converter;
	private final String bucket;

	public ConversionService(ObjectStorage storage, DocumentRepository repository, DocumentConverter converter,
			@Value("${minio.bucket}") String bucket) {
		this.storage = storage;
		this.repository = repository;
		this.converter = converter;
		this.bucket = bucket;
	}

	public void convert(long documentId) {
		Document document = repository.findById(documentId).orElse(null);
		if (document == null) {
			log.warn("文档转换找不到元数据: documentId={}", documentId);
			return;
		}
		String extension = document.getExtension();
		if (SKIPPED_EXTENSIONS.contains(extension)) {
			log.info("文档转换跳过: documentId={}, extension={}", documentId, extension);
			return;
		}
		try {
			if (PASSTHROUGH_EXTENSIONS.contains(extension)) {
				markConverted(document, document.getObjectKey());
				return;
			}
			byte[] original;
			try (InputStream input = storage.get(bucket, document.getObjectKey())) {
				original = input.readAllBytes();
			}
			catch (IOException ex) {
				throw new IllegalStateException("cannot read original", ex);
			}
			byte[] markdown = converter.convert(new ConversionRequest(document.getId(), document.getOriginalFilename(),
					extension, original));
			String convertedKey = "converted/" + documentId + "/" + filenameOf(document.getObjectKey()) + ".md";
			storage.put(bucket, convertedKey, new ByteArrayInputStream(markdown), markdown.length, "text/markdown");
			markConverted(document, convertedKey);
		}
		catch (Exception ex) {
			log.error("文档转换失败: documentId={}, extension={}, reason={}", documentId, extension, reasonOf(ex));
		}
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
	}

	private String filenameOf(String objectKey) {
		return objectKey.substring(objectKey.lastIndexOf('/') + 1);
	}
}
