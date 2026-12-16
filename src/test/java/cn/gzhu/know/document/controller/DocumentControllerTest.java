package cn.gzhu.know.document.controller;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.model.ChunkLevel;
import cn.gzhu.know.chunk.model.ChunkType;
import cn.gzhu.know.chunk.model.DocumentChunk;
import cn.gzhu.know.chunk.store.ChunkStore;
import cn.gzhu.know.conversion.async.ConversionTaskDispatcher;
import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.exception.ObjectStorageException;
import cn.gzhu.know.document.repository.DocumentRepository;
import cn.gzhu.know.document.service.DocumentDeleteService;
import cn.gzhu.know.document.service.DocumentListService;
import cn.gzhu.know.document.service.DocumentUploadService;
import cn.gzhu.know.document.storage.ObjectStorage;
import cn.gzhu.know.excel.ExcelSheetStore;
import cn.gzhu.know.excel.SheetRecord;
import cn.gzhu.know.excel.SheetTableGateway;
import cn.gzhu.know.vector.index.ChunkIndex;
import cn.gzhu.know.vector.model.ChunkVector;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentController.class)
@Import({DocumentUploadService.class, DocumentListService.class, DocumentDeleteService.class,
		DocumentControllerTest.Boundaries.class})
class DocumentControllerTest {

	private static final byte[] PDF = "%PDF-1.7\nknowledge\n%%EOF".getBytes(StandardCharsets.UTF_8);

	private static final byte[] OLE2 = {
			(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1,
			'c', 'o', 'n', 't', 'e', 'n', 't' };

	private static final byte[] ZIP = { 'P', 'K', 0x03, 0x04, 'c', 'o', 'n', 't', 'e', 'n', 't' };

	private static final byte[] TEXT = "中文文本内容\nknowledge".getBytes(StandardCharsets.UTF_8);

	private static final byte[] PNG = {
			(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D };

	private static final Pattern ORIGINAL_KEY_PATTERN = Pattern.compile(
			"documents/[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}/(.+)");

	@Autowired
	private MockMvc mvc;

	@Autowired
	private FakeObjectStorage storage;

	@Autowired
	private FakeDocumentRepository repository;

	@Autowired
	private FakeConversionTaskDispatcher dispatcher;

	@Autowired
	private FakeChunkIndex chunkIndex;

	@Autowired
	private FakeChunkStore chunkStore;

	@Autowired
	private FakeExcelSheetStore excelSheetStore;

	@Autowired
	private FakeSheetTableGateway sheetTableGateway;

	@BeforeEach
	void resetBoundaries() {
		storage.reset();
		repository.reset();
		dispatcher.reset();
		chunkIndex.reset();
		chunkStore.reset();
		excelSheetStore.reset();
		sheetTableGateway.reset();
	}

	@Test
	void uploadsPdfAndKeepsOriginalWithMetadata() throws Exception {
		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.documentId").value(1))
			.andExpect(jsonPath("$.status").value("UPLOADED"));

		String objectKey = soleStoredKey("report.pdf");
		assertArrayEquals(PDF, storage.objects.get(objectKey));

		Document saved = repository.documents.get(1L);
		assertNotNull(saved);
		assertEquals("report.pdf", saved.getOriginalFilename());
		assertEquals(objectKey, saved.getObjectKey());
		assertEquals("application/pdf", saved.getContentType());
		assertEquals("pdf", saved.getExtension());
		assertEquals(PDF.length, saved.getSizeBytes());
		assertEquals("UPLOADED", saved.getStatus());
		assertNotNull(saved.getCreatedAt());
		assertNotNull(saved.getUpdatedAt());
		assertNull(saved.getUploadUserId());
		assertNull(saved.getConvertedObjectKey());
	}

	@ParameterizedTest
	@MethodSource("supportedFormats")
	void acceptsEveryWhitelistedFormat(String extension, String contentType) throws Exception {
		byte[] content = validContent(extension);

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "sample." + extension, contentType, content)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.documentId").value(1))
			.andExpect(jsonPath("$.status").value("UPLOADED"));

		String objectKey = soleStoredKey("sample." + extension);
		assertArrayEquals(content, storage.objects.get(objectKey));
		Document saved = repository.documents.get(1L);
		assertEquals(objectKey, saved.getObjectKey());
		assertEquals(extension, saved.getExtension());
		assertEquals(1, dispatcher.dispatched.size());
	}

	@ParameterizedTest
	@MethodSource("spoofedFormats")
	void rejectsContentMismatchingExtension(String filename, String contentType, byte[] content) throws Exception {
		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", filename, contentType, content)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").value("文件内容与扩展名不一致"));

		assertEquals(0, storage.objects.size());
		assertEquals(0, storage.existsChecks.size());
		assertEquals(0, repository.documents.size());
		assertEquals(0, dispatcher.dispatched.size());
	}

	@ParameterizedTest
	@MethodSource("binaryTextContents")
	void rejectsBinaryContentDisguisedAsText(String extension, String contentType, byte[] content)
			throws Exception {
		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "notes." + extension, contentType, content)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").value("文件内容与扩展名不一致"));

		assertEquals(0, storage.objects.size());
		assertEquals(0, repository.documents.size());
		assertEquals(0, dispatcher.dispatched.size());
	}

	@ParameterizedTest
	@ValueSource(strings = { "txt", "md" })
	void acceptsPlainChineseText(String extension) throws Exception {
		String contentType = extension.equals("txt") ? "text/plain" : "text/markdown";
		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "notes." + extension, contentType, TEXT)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.documentId").value(1))
			.andExpect(jsonPath("$.status").value("UPLOADED"));

		String objectKey = soleStoredKey("notes." + extension);
		assertArrayEquals(TEXT, storage.objects.get(objectKey));
		assertEquals(1, dispatcher.dispatched.size());
	}

	@Test
	void rejectsUnsupportedExtension() throws Exception {
		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "malware.exe", "application/octet-stream", PDF)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").exists());

		assertEquals(0, storage.objects.size());
		assertEquals(0, repository.documents.size());
	}

	@Test
	void rejectsExtensionAndContentTypeMismatch() throws Exception {
		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "fake.pdf", "image/png", PDF)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").value("文件扩展名与 Content-Type 不一致"));

		assertEquals(0, storage.objects.size());
		assertEquals(0, repository.documents.size());
	}

	@Test
	void rejectsFileLargerThan50Mb() throws Exception {
		MockMultipartFile oversized = new MockMultipartFile("file", "huge.pdf", "application/pdf", PDF) {
			@Override
			public long getSize() {
				return 50L * 1024 * 1024 + 1;
			}
		};

		mvc.perform(multipart("/api/documents").file(oversized))
			.andExpect(status().isPayloadTooLarge())
			.andExpect(jsonPath("$.error").exists());

		assertEquals(0, storage.objects.size());
		assertEquals(0, repository.documents.size());
	}

	@Test
	void rejectsRequestWithoutFileField() throws Exception {
		mvc.perform(multipart("/api/documents"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").exists());
	}

	@Test
	void returnsBadGatewayWhenObjectStorageFails() throws Exception {
		storage.failNextPut = true;

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.error").value("文档上传失败，请稍后重试"));

		assertEquals(0, storage.objects.size());
		assertEquals(0, repository.documents.size());
	}

	@Test
	void removesStoredObjectWhenMetadataWriteFails() throws Exception {
		repository.failNextSave = true;

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.error").value("文档上传失败，请稍后重试"));

		assertEquals(0, storage.objects.size());
		assertEquals(0, repository.documents.size());
		assertEquals(1, repository.deletedObjectKeys.size());
	}

	@Test
	void removesDocumentRowWhenSaveFailsAfterInsert() throws Exception {
		repository.failAfterSave = true;

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.error").value("文档上传失败，请稍后重试"));

		assertEquals(0, storage.objects.size());
		assertEquals(0, repository.documents.size());
		assertEquals(1, repository.deletedObjectKeys.size());
	}

	@Test
	void keepsStoredObjectWhenMetadataRecordCleanupFails() throws Exception {
		repository.failAfterSave = true;
		repository.failNextDeleteByObjectKey = true;

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.error").value("文档上传失败，请稍后重试"));

		assertEquals(1, storage.objects.size());
		assertEquals(1, repository.documents.size());
	}

	@Test
	void keepsOriginalFailureWhenStoredObjectCleanupFails() throws Exception {
		repository.failNextSave = true;
		storage.failNextDelete = true;

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.error").value("文档上传失败，请稍后重试"));

		assertEquals(1, repository.deletedObjectKeys.size());
		assertEquals(0, repository.documents.size());
		assertEquals(1, storage.objects.size());
	}

	@Test
	void retriesWithNewObjectKeyWhenGeneratedKeyAlreadyExists() throws Exception {
		storage.conflictsRemaining = 1;

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.documentId").value(1))
			.andExpect(jsonPath("$.status").value("UPLOADED"));

		assertEquals(2, storage.existsChecks.size());
		assertNotEquals(storage.existsChecks.get(0), storage.existsChecks.get(1));
		assertEquals(1, storage.conflictingKeys.size());
		assertFalse(storage.objects.containsKey(storage.conflictingKeys.get(0)));

		Document saved = repository.documents.get(1L);
		assertOriginalKey(saved.getObjectKey(), "report.pdf");
		assertNotEquals(storage.conflictingKeys.get(0), saved.getObjectKey());
		assertEquals(saved.getObjectKey(), storage.existsChecks.get(1));
		assertArrayEquals(PDF, storage.objects.get(saved.getObjectKey()));
	}

	@Test
	void returnsBadGatewayWhenObjectKeyCollisionRetriesExhausted() throws Exception {
		storage.conflictsRemaining = 3;

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.error").value("文档上传失败，请稍后重试"));

		assertEquals(3, storage.existsChecks.size());
		assertEquals(3, new LinkedHashSet<>(storage.existsChecks).size());
		assertEquals(0, storage.objects.size());
		assertEquals(0, repository.documents.size());
	}

	@Test
	void allocatesDistinctObjectsForRepeatedUploads() throws Exception {
		for (int expectedId = 1; expectedId <= 2; expectedId++) {
			mvc.perform(multipart("/api/documents")
					.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.documentId").value(expectedId))
				.andExpect(jsonPath("$.status").value("UPLOADED"));
		}

		Document first = repository.documents.get(1L);
		Document second = repository.documents.get(2L);
		assertNotNull(first);
		assertNotNull(second);
		assertOriginalKey(first.getObjectKey(), "report.pdf");
		assertOriginalKey(second.getObjectKey(), "report.pdf");
		assertNotEquals(first.getObjectKey(), second.getObjectKey());
		assertArrayEquals(PDF, storage.objects.get(first.getObjectKey()));
		assertArrayEquals(PDF, storage.objects.get(second.getObjectKey()));
		assertEquals(2, storage.objects.size());
		assertEquals(2, repository.documents.size());
	}

	@Test
	void sanitizesObjectKeyButKeepsOriginalFilenameInMetadata() throws Exception {
		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "../../report 2024?.pdf", "application/pdf", PDF)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.documentId").value(1));

		String objectKey = soleStoredKey("report_2024_.pdf");
		assertArrayEquals(PDF, storage.objects.get(objectKey));
		Document saved = repository.documents.get(1L);
		assertEquals("../../report 2024?.pdf", saved.getOriginalFilename());
		assertEquals(objectKey, saved.getObjectKey());
	}

	@Test
	void listsEmptyDocumentsWithDefaultPagination() throws Exception {
		mvc.perform(get("/api/documents"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items").isArray())
			.andExpect(jsonPath("$.items").isEmpty())
			.andExpect(jsonPath("$.total").value(0))
			.andExpect(jsonPath("$.page").value(1))
			.andExpect(jsonPath("$.size").value(20));
	}

	@Test
	void listsUndeletedDocumentsByIdDescendingWithPagination() throws Exception {
		repository.documents.put(1L, document(1L, false, "2026-12-16T10:00:00.123"));
		repository.documents.put(2L, document(2L, false, "2026-12-16T10:01:00.456"));
		repository.documents.put(3L, document(3L, false, "2026-12-16T10:02:00.789"));
		repository.documents.put(4L, document(4L, true, "2026-12-16T10:03:00.000"));

		mvc.perform(get("/api/documents").param("page", "1").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(3))
			.andExpect(jsonPath("$.page").value(1))
			.andExpect(jsonPath("$.size").value(2))
			.andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.items[0].documentId").value(3))
			.andExpect(jsonPath("$.items[1].documentId").value(2));

		mvc.perform(get("/api/documents").param("page", "2").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(3))
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].documentId").value(1));

		mvc.perform(get("/api/documents").param("page", "9").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(3))
			.andExpect(jsonPath("$.items").isEmpty());
	}

	@Test
	void mapsListFieldsAndHidesInternalFields() throws Exception {
		Document document = document(5L, false, "2026-12-16T10:00:00.123");
		document.setOriginalFilename("report.pdf");
		document.setExtension("pdf");
		document.setContentType("application/pdf");
		document.setSizeBytes(1024L);
		document.setStatus("VECTOR_STORED");
		document.setUpdatedAt(LocalDateTime.of(2026, 12, 16, 10, 1, 0, 456_000_000));
		document.setObjectKey("documents/uuid/report.pdf");
		document.setConvertedObjectKey("converted/5/report.md");
		document.setUploadUserId(99L);
		repository.documents.put(5L, document);

		mvc.perform(get("/api/documents"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[0].documentId").value(5))
			.andExpect(jsonPath("$.items[0].originalFilename").value("report.pdf"))
			.andExpect(jsonPath("$.items[0].extension").value("pdf"))
			.andExpect(jsonPath("$.items[0].contentType").value("application/pdf"))
			.andExpect(jsonPath("$.items[0].sizeBytes").value(1024))
			.andExpect(jsonPath("$.items[0].status").value("VECTOR_STORED"))
			.andExpect(jsonPath("$.items[0].createdAt").value("2026-12-16T10:00:00.123"))
			.andExpect(jsonPath("$.items[0].updatedAt").value("2026-12-16T10:01:00.456"))
			.andExpect(jsonPath("$.items[0].objectKey").doesNotExist())
			.andExpect(jsonPath("$.items[0].convertedObjectKey").doesNotExist())
			.andExpect(jsonPath("$.items[0].deletedAt").doesNotExist())
			.andExpect(jsonPath("$.items[0].uploadUserId").doesNotExist());
	}

	@Test
	void acceptsMaximumPageSize() throws Exception {
		repository.documents.put(1L, document(1L, false, "2026-12-16T10:00:00.123"));

		mvc.perform(get("/api/documents").param("size", "100"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.size").value(100))
			.andExpect(jsonPath("$.items.length()").value(1));
	}

	@ParameterizedTest
	@ValueSource(strings = { "page=0", "page=-1", "page=abc", "size=0", "size=-1", "size=101", "size=abc" })
	void rejectsInvalidPaginationParameters(String query) throws Exception {
		mvc.perform(get("/api/documents?" + query))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").value("请求参数不合法"));
	}

	@Test
	void allowsPageBeyondLastPage() throws Exception {
		repository.documents.put(1L, document(1L, false, "2026-12-16T10:00:00.123"));

		mvc.perform(get("/api/documents").param("page", "2147483647").param("size", "100"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(1))
			.andExpect(jsonPath("$.items").isEmpty());
	}

	@Test
	void deleteCleansAllDerivedDataAndKeepsRecord() throws Exception {
		Document document = seedDocument(1L, "CONVERTED");
		storage.objects.put(document.getObjectKey(), "original".getBytes(StandardCharsets.UTF_8));
		storage.objects.put("converted/1/report.md", "# report".getBytes(StandardCharsets.UTF_8));
		storage.objects.put("converted/1/images/figure.png", "image".getBytes(StandardCharsets.UTF_8));
		storage.objects.put("converted/2/keep.md", "# keep".getBytes(StandardCharsets.UTF_8));
		chunkStore.chunks.put(1L, List.of(new ChunkDraft(ChunkLevel.LEAF, ChunkType.TEXT, "section", "body", null)));
		excelSheetStore.tables.put(1L, List.of("x1s0", "x1s1"));
		sheetTableGateway.tables.addAll(List.of("x1s0", "x1s1"));
		LocalDateTime originalUpdatedAt = document.getUpdatedAt();

		mvc.perform(delete("/api/documents/1"))
			.andExpect(status().isNoContent());

		Document kept = repository.documents.get(1L);
		assertNotNull(kept);
		assertEquals("CONVERTED", kept.getStatus());
		assertEquals(originalUpdatedAt, kept.getUpdatedAt());
		assertNotNull(kept.getDeletedAt());
		assertEquals(List.of(1L), chunkIndex.deletedDocuments);
		assertFalse(chunkStore.chunks.containsKey(1L));
		assertTrue(sheetTableGateway.tables.isEmpty());
		assertEquals(List.of("x1s0", "x1s1"), sheetTableGateway.dropped);
		assertFalse(excelSheetStore.tables.containsKey(1L));
		assertEquals(1, excelSheetStore.deletedDocuments.size());
		assertEquals(Set.of("converted/2/keep.md"), storage.objects.keySet());

		mvc.perform(get("/api/documents"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(0))
			.andExpect(jsonPath("$.items").isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = { "INIT", "UPLOADED", "CONVERTED", "CHUNKED", "VECTOR_STORED" })
	void deleteWorksForAnyStatus(String status) throws Exception {
		seedDocument(1L, status);

		mvc.perform(delete("/api/documents/1"))
			.andExpect(status().isNoContent());

		Document kept = repository.documents.get(1L);
		assertEquals(status, kept.getStatus());
		assertNotNull(kept.getDeletedAt());
	}

	@Test
	void deleteHandlesTextDocumentWhoseConvertedKeyEqualsOriginal() throws Exception {
		Document document = seedDocument(1L, "CONVERTED");
		document.setOriginalFilename("notes.md");
		document.setExtension("md");
		document.setObjectKey("documents/uuid-notes/notes.md");
		document.setConvertedObjectKey("documents/uuid-notes/notes.md");
		storage.objects.put(document.getObjectKey(), "# notes".getBytes(StandardCharsets.UTF_8));

		mvc.perform(delete("/api/documents/1"))
			.andExpect(status().isNoContent());

		assertTrue(storage.objects.isEmpty());
		assertNotNull(repository.documents.get(1L).getDeletedAt());
	}

	@Test
	void repeatedDeleteIsIdempotent() throws Exception {
		Document document = seedDocument(1L, "VECTOR_STORED");
		storage.objects.put(document.getObjectKey(), "original".getBytes(StandardCharsets.UTF_8));
		chunkStore.chunks.put(1L, List.of(new ChunkDraft(ChunkLevel.LEAF, ChunkType.TEXT, "section", "body", null)));

		mvc.perform(delete("/api/documents/1"))
			.andExpect(status().isNoContent());
		LocalDateTime deletedAt = repository.documents.get(1L).getDeletedAt();

		mvc.perform(delete("/api/documents/1"))
			.andExpect(status().isNoContent());

		assertEquals(deletedAt, repository.documents.get(1L).getDeletedAt());
		assertEquals(List.of(1L, 1L), chunkIndex.deletedDocuments);
		assertTrue(storage.objects.isEmpty());
	}

	@Test
	void deleteMissingDocumentReturnsNotFound() throws Exception {
		mvc.perform(delete("/api/documents/999"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error").value("文档不存在"));

		assertTrue(chunkIndex.deletedDocuments.isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = { "abc", "1.5", "0", "-1" })
	void deleteInvalidIdReturnsBadRequest(String id) throws Exception {
		seedDocument(1L, "UPLOADED");

		mvc.perform(delete("/api/documents/" + id))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error").value("请求参数不合法"));

		assertTrue(chunkIndex.deletedDocuments.isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = { "elasticsearch", "chunk", "excel-drop", "excel-metadata", "minio-original",
			"minio-converted" })
	void cleanupFailureReturnsBadGatewayAndRetrySucceeds(String step) throws Exception {
		Document document = seedDocument(1L, "VECTOR_STORED");
		storage.objects.put(document.getObjectKey(), "original".getBytes(StandardCharsets.UTF_8));
		storage.objects.put("converted/1/report.md", "# report".getBytes(StandardCharsets.UTF_8));
		storage.objects.put("converted/1/images/figure.png", "image".getBytes(StandardCharsets.UTF_8));
		chunkStore.chunks.put(1L, List.of(new ChunkDraft(ChunkLevel.LEAF, ChunkType.TEXT, "section", "body", null)));
		excelSheetStore.tables.put(1L, List.of("x1s0"));
		sheetTableGateway.tables.add("x1s0");
		switch (step) {
			case "elasticsearch" -> chunkIndex.failNextDelete = true;
			case "chunk" -> chunkStore.failNextDelete = true;
			case "excel-drop" -> sheetTableGateway.failNextDrop = true;
			case "excel-metadata" -> excelSheetStore.failNextDelete = true;
			case "minio-original" -> storage.failNextDelete = true;
			case "minio-converted" -> storage.failNextDeletePrefix = true;
			default -> throw new IllegalArgumentException(step);
		}

		mvc.perform(delete("/api/documents/1"))
			.andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.error").value("文档删除失败，请稍后重试"));

		assertNotNull(repository.documents.get(1L).getDeletedAt());
		mvc.perform(get("/api/documents"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items").isEmpty());
		switch (step) {
			case "elasticsearch" -> {
				assertTrue(chunkStore.chunks.containsKey(1L));
				assertTrue(storage.objects.containsKey(document.getObjectKey()));
				assertTrue(sheetTableGateway.tables.contains("x1s0"));
			}
			case "chunk" -> {
				assertTrue(storage.objects.containsKey(document.getObjectKey()));
				assertTrue(sheetTableGateway.tables.contains("x1s0"));
			}
			case "excel-drop" -> {
				assertTrue(excelSheetStore.tables.containsKey(1L));
				assertTrue(storage.objects.containsKey(document.getObjectKey()));
			}
			case "excel-metadata" -> {
				assertTrue(excelSheetStore.tables.containsKey(1L));
				assertTrue(storage.objects.containsKey(document.getObjectKey()));
			}
			case "minio-original" -> {
				assertTrue(storage.objects.containsKey(document.getObjectKey()));
				assertTrue(storage.objects.containsKey("converted/1/report.md"));
			}
			case "minio-converted" -> {
				assertFalse(storage.objects.containsKey(document.getObjectKey()));
				assertTrue(storage.objects.containsKey("converted/1/report.md"));
			}
			default -> throw new IllegalArgumentException(step);
		}

		mvc.perform(delete("/api/documents/1"))
			.andExpect(status().isNoContent());

		assertTrue(chunkStore.chunks.isEmpty());
		assertTrue(sheetTableGateway.tables.isEmpty());
		assertTrue(excelSheetStore.tables.isEmpty());
		assertTrue(storage.objects.isEmpty());
		assertNotNull(repository.documents.get(1L).getDeletedAt());
	}

	private Document seedDocument(long id, String status) {
		Document document = document(id, false, "2026-12-16T10:00:00.123");
		document.setStatus(status);
		document.setObjectKey("documents/uuid-" + id + "/report.pdf");
		repository.documents.put(id, document);
		return document;
	}

	private static Document document(long id, boolean deleted, String createdAt) {
		Document document = new Document();
		document.setId(id);
		document.setOriginalFilename("report.pdf");
		document.setObjectKey("documents/uuid-" + id + "/report.pdf");
		document.setContentType("application/pdf");
		document.setExtension("pdf");
		document.setSizeBytes(1024L);
		document.setStatus("UPLOADED");
		LocalDateTime created = LocalDateTime.parse(createdAt);
		document.setCreatedAt(created);
		document.setUpdatedAt(created);
		if (deleted) {
			document.setDeletedAt(created.plusDays(1));
		}
		return document;
	}

	private static Stream<Arguments> supportedFormats() {
		return Stream.of(
				Arguments.of("pdf", "application/pdf"),
				Arguments.of("doc", "application/msword"),
				Arguments.of("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
				Arguments.of("txt", "text/plain; charset=UTF-8"),
				Arguments.of("md", "text/markdown"),
				Arguments.of("xls", "application/vnd.ms-excel"),
				Arguments.of("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
	}

	private static byte[] validContent(String extension) {
		return switch (extension) {
			case "pdf" -> PDF;
			case "doc", "xls" -> OLE2;
			case "docx", "xlsx" -> ZIP;
			default -> TEXT;
		};
	}

	private static Stream<Arguments> spoofedFormats() {
		return Stream.of(
				Arguments.of("fake.xlsx",
						"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", PDF),
				Arguments.of("fake.docx",
						"application/vnd.openxmlformats-officedocument.wordprocessingml.document", PDF),
				Arguments.of("fake.md", "text/markdown", PDF),
				Arguments.of("fake.txt", "text/plain", PDF),
				Arguments.of("fake.pdf", "application/pdf", TEXT),
				Arguments.of("fake.doc", "application/msword", TEXT),
				Arguments.of("fake.xls", "application/vnd.ms-excel", TEXT),
				Arguments.of("fake.docx",
						"application/vnd.openxmlformats-officedocument.wordprocessingml.document", OLE2));
	}

	private static Stream<Arguments> binaryTextContents() {
		byte[] nulBytes = { 'h', 'e', 'l', 'l', 'o', 0, 'w', 'o', 'r', 'l', 'd' };
		byte[] controls = new byte[64];
		for (int i = 0; i < controls.length; i++) {
			controls[i] = (byte) (i % 0x1F + 1);
		}
		byte[] jpeg = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 'J', 'F', 'I', 'F' };
		return Stream.of(
				Arguments.of("txt", "text/plain", nulBytes),
				Arguments.of("md", "text/markdown", nulBytes),
				Arguments.of("txt", "text/plain", PNG),
				Arguments.of("md", "text/markdown", OLE2),
				Arguments.of("txt", "text/plain", ZIP),
				Arguments.of("md", "text/markdown", jpeg),
				Arguments.of("md", "text/markdown", controls));
	}

	private String soleStoredKey(String sanitizedFilename) {
		assertEquals(1, storage.objects.size());
		String objectKey = storage.objects.keySet().iterator().next();
		assertOriginalKey(objectKey, sanitizedFilename);
		return objectKey;
	}

	private static void assertOriginalKey(String objectKey, String sanitizedFilename) {
		Matcher matcher = ORIGINAL_KEY_PATTERN.matcher(objectKey);
		assertTrue(matcher.matches(), "对象键不符合 documents/{v4 UUID}/{文件名}: " + objectKey);
		assertEquals(sanitizedFilename, matcher.group(1));
	}

	@TestConfiguration
	static class Boundaries {

		@Bean
		FakeObjectStorage objectStorage() {
			return new FakeObjectStorage();
		}

		@Bean
		FakeDocumentRepository documentRepository() {
			return new FakeDocumentRepository();
		}

		@Bean
		FakeConversionTaskDispatcher conversionTaskDispatcher() {
			return new FakeConversionTaskDispatcher();
		}

		@Bean
		FakeChunkIndex chunkIndex() {
			return new FakeChunkIndex();
		}

		@Bean
		FakeChunkStore chunkStore() {
			return new FakeChunkStore();
		}

		@Bean
		FakeExcelSheetStore excelSheetStore() {
			return new FakeExcelSheetStore();
		}

		@Bean
		FakeSheetTableGateway sheetTableGateway() {
			return new FakeSheetTableGateway();
		}
	}

	static class FakeConversionTaskDispatcher implements ConversionTaskDispatcher {

		final List<Long> dispatched = new ArrayList<>();

		@Override
		public void dispatch(long documentId) {
			dispatched.add(documentId);
		}

		void reset() {
			dispatched.clear();
		}
	}

	static class FakeObjectStorage implements ObjectStorage {

		final Map<String, byte[]> objects = new LinkedHashMap<>();
		final List<String> existsChecks = new ArrayList<>();
		final List<String> conflictingKeys = new ArrayList<>();
		int conflictsRemaining;
		final List<String> deletePrefixes = new ArrayList<>();
		boolean failNextPut;
		boolean failNextDelete;
		boolean failNextDeletePrefix;

		@Override
		public void ensureBucket(String bucket) {
		}

		@Override
		public boolean exists(String bucket, String key) {
			existsChecks.add(key);
			if (conflictsRemaining > 0) {
				conflictsRemaining--;
				conflictingKeys.add(key);
				return true;
			}
			return objects.containsKey(key);
		}

		@Override
		public void put(String bucket, String key, InputStream content, long size, String contentType) {
			if (failNextPut) {
				failNextPut = false;
				throw new ObjectStorageException("object storage unavailable");
			}
			try (InputStream input = content) {
				objects.put(key, input.readAllBytes());
			}
			catch (IOException ex) {
				throw new ObjectStorageException("cannot read upload", ex);
			}
		}

		@Override
		public InputStream get(String bucket, String key) {
			return new ByteArrayInputStream(objects.get(key));
		}

		@Override
		public void delete(String bucket, String key) {
			if (failNextDelete) {
				failNextDelete = false;
				throw new ObjectStorageException("object delete unavailable");
			}
			objects.remove(key);
		}

		@Override
		public void deleteByPrefix(String bucket, String prefix) {
			if (failNextDeletePrefix) {
				failNextDeletePrefix = false;
				throw new ObjectStorageException("object prefix delete unavailable");
			}
			deletePrefixes.add(prefix);
			objects.keySet().removeIf(key -> key.startsWith(prefix));
		}

		void reset() {
			objects.clear();
			existsChecks.clear();
			conflictingKeys.clear();
			deletePrefixes.clear();
			conflictsRemaining = 0;
			failNextPut = false;
			failNextDelete = false;
			failNextDeletePrefix = false;
		}
	}

	static class FakeDocumentRepository implements DocumentRepository {

		final Map<Long, Document> documents = new LinkedHashMap<>();
		final List<String> deletedObjectKeys = new ArrayList<>();
		long nextId = 1;
		boolean failNextSave;
		boolean failAfterSave;
		boolean failNextDeleteByObjectKey;
		boolean failNextMarkDeleted;

		@Override
		public void save(Document document) {
			if (failNextSave) {
				failNextSave = false;
				throw new IllegalStateException("database unavailable");
			}
			document.setId(nextId++);
			documents.put(document.getId(), document);
			if (failAfterSave) {
				failAfterSave = false;
				throw new IllegalStateException("commit failed");
			}
		}

		@Override
		public Optional<Document> findById(long id) {
			return Optional.ofNullable(documents.get(id));
		}

		@Override
		public void update(Document document) {
			documents.put(document.getId(), document);
		}

		@Override
		public void deleteById(long id) {
			documents.remove(id);
		}

		@Override
		public void deleteByObjectKey(String objectKey) {
			if (failNextDeleteByObjectKey) {
				failNextDeleteByObjectKey = false;
				throw new IllegalStateException("delete failed");
			}
			deletedObjectKeys.add(objectKey);
			documents.values().removeIf(document -> objectKey.equals(document.getObjectKey()));
		}

		@Override
		public List<Document> findActive(long offset, int size) {
			return documents.values().stream()
				.filter(document -> document.getDeletedAt() == null)
				.sorted((left, right) -> Long.compare(right.getId(), left.getId()))
				.skip(offset)
				.limit(size)
				.toList();
		}

		@Override
		public long countActive() {
			return documents.values().stream()
				.filter(document -> document.getDeletedAt() == null)
				.count();
		}

		@Override
		public boolean markDeleted(long id) {
			if (failNextMarkDeleted) {
				failNextMarkDeleted = false;
				throw new IllegalStateException("mark failed");
			}
			Document document = documents.get(id);
			if (document == null || document.getDeletedAt() != null) {
				return false;
			}
			document.setDeletedAt(LocalDateTime.now());
			return true;
		}

		@Override
		public boolean markConverted(long id, String convertedObjectKey) {
			Document document = documents.get(id);
			if (document == null || document.getDeletedAt() != null
					|| !"UPLOADED".equals(document.getStatus())) {
				return false;
			}
			document.setConvertedObjectKey(convertedObjectKey);
			document.setStatus("CONVERTED");
			document.setUpdatedAt(java.time.LocalDateTime.now());
			return true;
		}

		@Override
		public boolean markChunked(long id) {
			Document document = documents.get(id);
			if (document == null || document.getDeletedAt() != null
					|| !"CONVERTED".equals(document.getStatus())) {
				return false;
			}
			document.setStatus("CHUNKED");
			document.setUpdatedAt(java.time.LocalDateTime.now());
			return true;
		}

		@Override
		public boolean markVectorStored(long id) {
			Document document = documents.get(id);
			if (document == null || document.getDeletedAt() != null
					|| !"CHUNKED".equals(document.getStatus())) {
				return false;
			}
			document.setStatus("VECTOR_STORED");
			document.setUpdatedAt(java.time.LocalDateTime.now());
			return true;
		}

		void reset() {
			documents.clear();
			deletedObjectKeys.clear();
			nextId = 1;
			failNextSave = false;
			failAfterSave = false;
			failNextDeleteByObjectKey = false;
			failNextMarkDeleted = false;
		}
	}

	static class FakeChunkIndex implements ChunkIndex {

		final List<Long> deletedDocuments = new ArrayList<>();
		boolean failNextDelete;

		@Override
		public void ensureIndex() {
		}

		@Override
		public void deleteByDocument(long documentId) {
			if (failNextDelete) {
				failNextDelete = false;
				throw new IllegalStateException("elasticsearch unavailable");
			}
			deletedDocuments.add(documentId);
		}

		@Override
		public void index(List<ChunkVector> vectors) {
		}

		void reset() {
			deletedDocuments.clear();
			failNextDelete = false;
		}
	}

	static class FakeChunkStore implements ChunkStore {

		final Map<Long, List<ChunkDraft>> chunks = new LinkedHashMap<>();
		boolean failNextDelete;

		@Override
		public boolean replaceAndMarkChunked(long documentId, List<ChunkDraft> drafts) {
			chunks.put(documentId, drafts);
			return true;
		}

		@Override
		public List<DocumentChunk> findLeaves(long documentId) {
			return List.of();
		}

		@Override
		public void deleteByDocument(long documentId) {
			if (failNextDelete) {
				failNextDelete = false;
				throw new IllegalStateException("chunk delete unavailable");
			}
			chunks.remove(documentId);
		}

		void reset() {
			chunks.clear();
			failNextDelete = false;
		}
	}

	static class FakeExcelSheetStore implements ExcelSheetStore {

		final Map<Long, List<String>> tables = new LinkedHashMap<>();
		final List<Long> deletedDocuments = new ArrayList<>();
		boolean failNextDelete;

		@Override
		public List<String> tableNames(long documentId) {
			return tables.getOrDefault(documentId, List.of());
		}

		@Override
		public void replaceAll(long documentId, List<SheetRecord> sheets) {
		}

		@Override
		public void deleteByDocument(long documentId) {
			if (failNextDelete) {
				failNextDelete = false;
				throw new IllegalStateException("excel metadata delete unavailable");
			}
			deletedDocuments.add(documentId);
			tables.remove(documentId);
		}

		void reset() {
			tables.clear();
			deletedDocuments.clear();
			failNextDelete = false;
		}
	}

	static class FakeSheetTableGateway implements SheetTableGateway {

		final Set<String> tables = new LinkedHashSet<>();
		final List<String> dropped = new ArrayList<>();
		boolean failNextDrop;

		@Override
		public void drop(String tableName) {
			if (failNextDrop) {
				failNextDrop = false;
				throw new IllegalStateException("drop unavailable");
			}
			dropped.add(tableName);
			tables.remove(tableName);
		}

		@Override
		public void create(String tableName, int columnCount) {
		}

		@Override
		public void insert(String tableName, int columnCount, List<Object[]> rows) {
		}

		void reset() {
			tables.clear();
			dropped.clear();
			failNextDrop = false;
		}
	}
}
