package cn.gzhu.know.chunk.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import cn.gzhu.know.chunk.event.DocumentChunkedEvent;
import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.splitter.ChunkSplitter;
import cn.gzhu.know.chunk.store.ChunkStore;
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
public class ChunkingService {

	private static final Logger log = LoggerFactory.getLogger(ChunkingService.class);

	private final DocumentRepository repository;
	private final ObjectStorage storage;
	private final ChunkSplitter splitter;
	private final ChunkStore chunkStore;
	private final ApplicationEventPublisher events;
	private final String bucket;

	public ChunkingService(DocumentRepository repository, ObjectStorage storage, ChunkSplitter splitter,
			ChunkStore chunkStore, ApplicationEventPublisher events, @Value("${minio.bucket}") String bucket) {
		this.repository = repository;
		this.storage = storage;
		this.splitter = splitter;
		this.chunkStore = chunkStore;
		this.events = events;
		this.bucket = bucket;
	}

	public void chunk(long documentId) {
		Document document = repository.findById(documentId).orElse(null);
		if (document == null) {
			log.warn("文档分块找不到元数据: documentId={}", documentId);
			return;
		}
		if (document.getDeletedAt() != null) {
			log.info("文档分块跳过: documentId={}, reason=deleted", documentId);
			return;
		}
		if (!DocumentStatus.CONVERTED.name().equals(document.getStatus())) {
			log.info("文档分块跳过: documentId={}, status={}", documentId, document.getStatus());
			return;
		}
		if (document.getConvertedObjectKey() == null) {
			log.warn("文档分块缺少转换产物对象键: documentId={}", documentId);
			return;
		}
		try {
			String markdown = read(storage.get(bucket, document.getConvertedObjectKey()));
			List<ChunkDraft> drafts = splitter.split(markdown);
			if (!chunkStore.replaceAndMarkChunked(documentId, drafts)) {
				log.info("文档分块跳过: documentId={}, reason=document-deleted-or-status-mismatch", documentId);
				return;
			}
			events.publishEvent(new DocumentChunkedEvent(documentId));
			log.info("文档分块完成: documentId={}, chunks={}", documentId, drafts.size());
		}
		catch (Exception ex) {
			log.error("文档分块失败: documentId={}, reason={}", documentId, ex.getClass().getSimpleName());
		}
	}

	private String read(InputStream input) throws IOException {
		try (InputStream source = input) {
			return new String(source.readAllBytes(), StandardCharsets.UTF_8);
		}
	}
}
