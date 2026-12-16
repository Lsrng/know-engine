package cn.gzhu.know.document.service;

import java.util.List;

import cn.gzhu.know.chunk.store.ChunkStore;
import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.exception.DocumentDeletionException;
import cn.gzhu.know.document.exception.DocumentNotFoundException;
import cn.gzhu.know.document.exception.InvalidRequestException;
import cn.gzhu.know.document.repository.DocumentRepository;
import cn.gzhu.know.document.storage.ObjectStorage;
import cn.gzhu.know.excel.ExcelSheetStore;
import cn.gzhu.know.excel.SheetTableGateway;
import cn.gzhu.know.vector.index.ChunkIndex;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DocumentDeleteService {

	private static final Logger log = LoggerFactory.getLogger(DocumentDeleteService.class);

	private static final String FAILURE_MESSAGE = "文档删除失败，请稍后重试";

	private final DocumentRepository repository;

	private final ChunkIndex chunkIndex;

	private final ChunkStore chunkStore;

	private final ExcelSheetStore excelSheetStore;

	private final SheetTableGateway sheetTableGateway;

	private final ObjectStorage storage;

	private final String bucket;

	public DocumentDeleteService(DocumentRepository repository, ChunkIndex chunkIndex, ChunkStore chunkStore,
			ExcelSheetStore excelSheetStore, SheetTableGateway sheetTableGateway, ObjectStorage storage,
			@Value("${minio.bucket}") String bucket) {
		this.repository = repository;
		this.chunkIndex = chunkIndex;
		this.chunkStore = chunkStore;
		this.excelSheetStore = excelSheetStore;
		this.sheetTableGateway = sheetTableGateway;
		this.storage = storage;
		this.bucket = bucket;
	}

	public void delete(long documentId) {
		if (documentId <= 0) {
			throw new InvalidRequestException("请求参数不合法");
		}
		Document document = repository.findById(documentId).orElseThrow(DocumentNotFoundException::new);

		try {
			repository.markDeleted(documentId);
		}
		catch (RuntimeException ex) {
			fail(documentId, "mark-deleted", ex);
		}

		try {
			chunkIndex.deleteByDocument(documentId);
		}
		catch (RuntimeException ex) {
			fail(documentId, "elasticsearch", ex);
		}

		try {
			chunkStore.deleteByDocument(documentId);
		}
		catch (RuntimeException ex) {
			fail(documentId, "chunk", ex);
		}

		List<String> tables;
		try {
			tables = excelSheetStore.tableNames(documentId);
		}
		catch (RuntimeException ex) {
			fail(documentId, "excel-table-lookup", ex);
			return;
		}
		for (String table : tables) {
			try {
				sheetTableGateway.drop(table);
			}
			catch (RuntimeException ex) {
				fail(documentId, "excel-table-drop", ex);
			}
		}
		try {
			excelSheetStore.deleteByDocument(documentId);
		}
		catch (RuntimeException ex) {
			fail(documentId, "excel-metadata", ex);
		}

		try {
			storage.delete(bucket, document.getObjectKey());
		}
		catch (RuntimeException ex) {
			fail(documentId, "minio-original", ex);
		}
		try {
			storage.deleteByPrefix(bucket, "converted/" + documentId + "/");
		}
		catch (RuntimeException ex) {
			fail(documentId, "minio-converted", ex);
		}
	}

	private void fail(long documentId, String step, RuntimeException ex) {
		log.error("文档删除失败: documentId={}, step={}, error={}", documentId, step, ex.getClass().getSimpleName());
		throw new DocumentDeletionException(FAILURE_MESSAGE);
	}
}
