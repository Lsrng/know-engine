package cn.gzhu.know.flow;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import cn.gzhu.know.chunk.async.AsyncChunkingTaskDispatcher;
import cn.gzhu.know.chunk.event.DocumentChunkedEvent;
import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.model.ChunkLevel;
import cn.gzhu.know.chunk.store.ChunkStore;
import cn.gzhu.know.chunk.service.ChunkingService;
import cn.gzhu.know.chunk.service.ChunkingTrigger;
import cn.gzhu.know.chunk.model.DocumentChunk;
import cn.gzhu.know.chunk.splitter.MarkdownChunkSplitter;
import cn.gzhu.know.conversion.async.AsyncConversionTaskDispatcher;
import cn.gzhu.know.conversion.engine.ConversionRequest;
import cn.gzhu.know.conversion.engine.ConversionResult;
import cn.gzhu.know.conversion.engine.DocumentConverter;
import cn.gzhu.know.conversion.engine.ExcelConverter;
import cn.gzhu.know.conversion.service.ConversionService;
import cn.gzhu.know.document.controller.DocumentController;
import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.entity.DocumentStatus;
import cn.gzhu.know.document.exception.ObjectStorageException;
import cn.gzhu.know.document.repository.DocumentRepository;
import cn.gzhu.know.document.service.DocumentDeleteService;
import cn.gzhu.know.document.service.DocumentListService;
import cn.gzhu.know.document.service.DocumentUploadService;
import cn.gzhu.know.document.storage.ObjectStorage;
import cn.gzhu.know.excel.ExcelSheetStore;
import cn.gzhu.know.excel.SheetTableGateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentController.class)
@RecordApplicationEvents
@Import({DocumentUploadService.class, DocumentListService.class, AsyncConversionTaskDispatcher.class, ConversionService.class,
		ChunkingTrigger.class, AsyncChunkingTaskDispatcher.class, ChunkingService.class, MarkdownChunkSplitter.class,
		ChunkingFlowTest.Boundaries.class})
class ChunkingFlowTest {

	private static final byte[] XLSX_CONTENT = {
			'P', 'K', 0x03, 0x04, 's', 'p', 'r', 'e', 'a', 'd', 's', 'h', 'e', 'e', 't' };

	@Autowired
	private MockMvc mvc;

	@Autowired
	private FakeObjectStorage storage;

	@Autowired
	private FakeDocumentRepository repository;

	@Autowired
	private FakeDocumentConverter converter;

	@Autowired
	private FakeExcelConverter excelConverter;

	@Autowired
	private FakeChunkStore chunkStore;

	@Autowired
	private ChunkingService chunkingService;

	@Autowired
	private ApplicationEvents events;

	@MockitoBean
	private DocumentDeleteService documentDeleteService;

	@MockitoBean
	private ExcelSheetStore excelSheetStore;

	@MockitoBean
	private SheetTableGateway sheetTableGateway;

	@BeforeEach
	void resetBoundaries() {
		storage.reset();
		repository.reset();
		converter.reset();
		excelConverter.reset();
		chunkStore.reset();
	}

	@Test
	void deletedDocumentSkipsChunking() {
		Document document = new Document();
		document.setId(1L);
		document.setStatus(DocumentStatus.CONVERTED.name());
		document.setConvertedObjectKey("converted/1/notes.md");
		document.setDeletedAt(LocalDateTime.now());
		repository.documents.put(1L, document);

		chunkingService.chunk(1L);

		assertEquals(DocumentStatus.CONVERTED.name(), document.getStatus());
		assertTrue(chunkStore.chunks.isEmpty());
		assertEquals(0, events.stream(DocumentChunkedEvent.class)
			.filter(event -> event.documentId() == 1L)
			.count());
	}

	@Test
	void inProgressDeletionAbortsChunkingWithoutChunksOrEvent() {
		Document document = new Document();
		document.setId(1L);
		document.setStatus(DocumentStatus.CONVERTED.name());
		document.setConvertedObjectKey("converted/1/notes.md");
		document.setUpdatedAt(LocalDateTime.now());
		repository.documents.put(1L, document);
		storage.objects.put("converted/1/notes.md", "# 笔记\n正文".getBytes(StandardCharsets.UTF_8));
		chunkStore.beforeReplace = () -> repository.markDeleted(1L);

		chunkingService.chunk(1L);

		assertEquals(DocumentStatus.CONVERTED.name(), document.getStatus());
		assertTrue(document.getDeletedAt() != null);
		assertTrue(chunkStore.chunks.isEmpty());
		assertEquals(0, events.stream(DocumentChunkedEvent.class)
			.filter(event -> event.documentId() == 1L)
			.count());
	}

	@Test
	void convertedPlainTextDocumentIsChunkedAutomatically() throws Exception {
		uploadMarkdown("# 笔记\n正文第一句。\n\n## 小节\n第二句。");

		Document document = repository.documents.get(1L);
		assertEquals(DocumentStatus.CHUNKED.name(), document.getStatus());
		List<ChunkDraft> drafts = chunkStore.chunks.get(1L);
		assertEquals(2, drafts.size());
		assertEquals(ChunkLevel.LEAF, drafts.get(0).level());
		assertEquals("笔记", drafts.get(0).sectionPath());
		assertEquals("正文第一句。", drafts.get(0).content());
		assertEquals("笔记 > 小节", drafts.get(1).sectionPath());
		assertNull(drafts.get(1).parentIndex());
	}

	@Test
	void spreadsheetSummaryIsChunkedPerSheet() throws Exception {
		excelConverter.result = Optional.of(new ConversionResult(
				("## 工作表：销售\n\n物理表名：`x1s0`\n\n## 工作表：库存\n\n物理表名：`x1s1`")
					.getBytes(StandardCharsets.UTF_8),
				List.of()));

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "sheet.xlsx",
						"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
						XLSX_CONTENT)))
			.andExpect(status().isOk());

		assertEquals(DocumentStatus.CHUNKED.name(), repository.documents.get(1L).getStatus());
		List<ChunkDraft> drafts = chunkStore.chunks.get(1L);
		assertEquals(2, drafts.size());
		assertEquals("工作表：销售", drafts.get(0).sectionPath());
		assertEquals("工作表：库存", drafts.get(1).sectionPath());
		assertTrue(drafts.get(0).content().contains("x1s0"));
	}

	@Test
	void spreadsheetWithNoStructuredSheetStaysUploadedAndUnchunked() throws Exception {
		excelConverter.result = Optional.empty();

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "sheet.xlsx",
						"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
						XLSX_CONTENT)))
			.andExpect(status().isOk());

		assertEquals(DocumentStatus.UPLOADED.name(), repository.documents.get(1L).getStatus());
		assertTrue(chunkStore.chunks.isEmpty());
	}

	@Test
	void failedConversionDoesNotChunk() throws Exception {
		converter.failure = new IllegalStateException("engine unavailable");

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "manual.pdf", "application/pdf",
						"%PDF-1.7\nknowledge\n%%EOF".getBytes(StandardCharsets.UTF_8))))
			.andExpect(status().isOk());

		assertEquals(DocumentStatus.UPLOADED.name(), repository.documents.get(1L).getStatus());
		assertTrue(chunkStore.chunks.isEmpty());
	}

	@Test
	void failedChunkingKeepsDocumentConverted() throws Exception {
		chunkStore.failure = new IllegalStateException("database unavailable");

		uploadMarkdown("# 笔记\n正文。");

		assertEquals(DocumentStatus.CONVERTED.name(), repository.documents.get(1L).getStatus());
		assertTrue(chunkStore.chunks.isEmpty());
	}

	@Test
	void rechunkingReplacesPreviousChunks() {
		uploadMarkdown("# 笔记\n正文第一句。\n\n## 小节\n第二句。");
		assertEquals(2, chunkStore.chunks.get(1L).size());

		Document document = repository.documents.get(1L);
		storage.objects.put(document.getObjectKey(), "# 新章\n只有一段。".getBytes(StandardCharsets.UTF_8));
		document.setStatus(DocumentStatus.CONVERTED.name());

		chunkingService.chunk(1L);

		List<ChunkDraft> replaced = chunkStore.chunks.get(1L);
		assertEquals(1, replaced.size());
		assertEquals("新章", replaced.get(0).sectionPath());
	}

	private void uploadMarkdown(String markdown) {
		try {
			mvc.perform(multipart("/api/documents")
					.file(new MockMultipartFile("file", "notes.md", "text/markdown",
							markdown.getBytes(StandardCharsets.UTF_8))))
				.andExpect(status().isOk());
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	@TestConfiguration
	static class Boundaries {

		@Bean
		TaskExecutor taskExecutor() {
			return Runnable::run;
		}

		@Bean
		FakeObjectStorage objectStorage() {
			return new FakeObjectStorage();
		}

		@Bean
		FakeDocumentRepository documentRepository() {
			return new FakeDocumentRepository();
		}

		@Bean
		FakeDocumentConverter documentConverter() {
			return new FakeDocumentConverter();
		}

		@Bean
		FakeExcelConverter excelConverter() {
			return new FakeExcelConverter();
		}

		@Bean
		FakeChunkStore chunkStore(FakeDocumentRepository documentRepository) {
			return new FakeChunkStore(documentRepository);
		}
	}

	static class FakeObjectStorage implements ObjectStorage {

		final Map<String, byte[]> objects = new LinkedHashMap<>();

		@Override
		public void ensureBucket(String bucket) {
		}

		@Override
		public boolean exists(String bucket, String key) {
			return objects.containsKey(key);
		}

		@Override
		public void put(String bucket, String key, InputStream content, long size, String contentType) {
			try (InputStream input = content) {
				objects.put(key, input.readAllBytes());
			}
			catch (IOException ex) {
				throw new ObjectStorageException("cannot read content", ex);
			}
		}

		@Override
		public InputStream get(String bucket, String key) {
			byte[] content = objects.get(key);
			if (content == null) {
				throw new ObjectStorageException("missing object", new IllegalStateException());
			}
			return new ByteArrayInputStream(content);
		}

		@Override
		public void delete(String bucket, String key) {
			objects.remove(key);
		}
		@Override
		public void deleteByPrefix(String bucket, String prefix) {
			objects.keySet().removeIf(key -> key.startsWith(prefix));
		}


		void reset() {
			objects.clear();
		}
	}

	static class FakeDocumentRepository implements DocumentRepository {

		final Map<Long, Document> documents = new LinkedHashMap<>();
		long nextId = 1;

		@Override
		public void save(Document document) {
			document.setId(nextId++);
			documents.put(document.getId(), document);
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
			documents.values().removeIf(document -> objectKey.equals(document.getObjectKey()));
		}

		@Override
		public boolean markDeleted(long id) {
			Document document = documents.get(id);
			if (document == null || document.getDeletedAt() != null) {
				return false;
			}
			document.setDeletedAt(java.time.LocalDateTime.now());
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
		@Override
		public java.util.List<Document> findActive(long offset, int size) {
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


		void reset() {
			documents.clear();
			nextId = 1;
		}
	}

	static class FakeDocumentConverter implements DocumentConverter {

		RuntimeException failure;

		@Override
		public ConversionResult convert(ConversionRequest request) {
			if (failure != null) {
				throw failure;
			}
			return new ConversionResult("# 转换结果\n".getBytes(StandardCharsets.UTF_8), List.of());
		}

		void reset() {
			failure = null;
		}
	}

	static class FakeExcelConverter implements ExcelConverter {

		Optional<ConversionResult> result = Optional.empty();

		@Override
		public Optional<ConversionResult> convert(ConversionRequest request) {
			return result;
		}

		void reset() {
			result = Optional.empty();
		}
	}

	static class FakeChunkStore implements ChunkStore {

		final Map<Long, List<ChunkDraft>> chunks = new LinkedHashMap<>();
		final FakeDocumentRepository documents;
		RuntimeException failure;
		Runnable beforeReplace;

		FakeChunkStore(FakeDocumentRepository documents) {
			this.documents = documents;
		}

		@Override
		public boolean replaceAndMarkChunked(long documentId, List<ChunkDraft> drafts) {
			if (failure != null) {
				throw failure;
			}
			if (beforeReplace != null) {
				beforeReplace.run();
			}
			if (!documents.markChunked(documentId)) {
				return false;
			}
			chunks.put(documentId, drafts);
			return true;
		}

		@Override
		public List<DocumentChunk> findLeaves(long documentId) {
			return List.of();
		}

		@Override
		public void deleteByDocument(long documentId) {
			chunks.remove(documentId);
		}

		void reset() {
			chunks.clear();
			failure = null;
			beforeReplace = null;
		}
	}
}
