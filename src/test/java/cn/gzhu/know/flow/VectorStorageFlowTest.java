package cn.gzhu.know.flow;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import cn.gzhu.know.chunk.async.AsyncChunkingTaskDispatcher;
import cn.gzhu.know.vector.service.VectorStorageService;
import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.store.ChunkStore;
import cn.gzhu.know.chunk.service.ChunkingService;
import cn.gzhu.know.chunk.service.ChunkingTrigger;
import cn.gzhu.know.chunk.model.DocumentChunk;
import cn.gzhu.know.chunk.splitter.MarkdownChunkSplitter;
import cn.gzhu.know.conversion.async.AsyncConversionTaskDispatcher;
import cn.gzhu.know.conversion.engine.ConversionRequest;
import cn.gzhu.know.conversion.engine.ConversionResult;
import cn.gzhu.know.conversion.engine.DocumentConverter;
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
import cn.gzhu.know.excel.ExcelFixtures;
import cn.gzhu.know.excel.ExcelSheetConverter;
import cn.gzhu.know.excel.ExcelSheetIngestor;
import cn.gzhu.know.excel.ExcelSheetStore;
import cn.gzhu.know.excel.ExcelSummaryMarkdown;
import cn.gzhu.know.excel.FesodSheetParser;
import cn.gzhu.know.excel.SheetRecord;
import cn.gzhu.know.excel.SheetTableGateway;
import cn.gzhu.know.vector.async.AsyncVectorStorageTaskDispatcher;
import cn.gzhu.know.vector.index.ChunkIndex;
import cn.gzhu.know.vector.model.ChunkVector;
import cn.gzhu.know.vector.embedding.EmbeddingClient;
import cn.gzhu.know.vector.service.VectorStorageTrigger;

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
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentController.class)
@Import({DocumentUploadService.class, DocumentListService.class, AsyncConversionTaskDispatcher.class, ConversionService.class,
		ChunkingTrigger.class, AsyncChunkingTaskDispatcher.class, ChunkingService.class, MarkdownChunkSplitter.class,
		VectorStorageTrigger.class, AsyncVectorStorageTaskDispatcher.class, VectorStorageService.class,
		ExcelSheetConverter.class, ExcelSheetIngestor.class, FesodSheetParser.class, ExcelSummaryMarkdown.class,
		VectorStorageFlowTest.Boundaries.class})
class VectorStorageFlowTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private FakeObjectStorage storage;

	@Autowired
	private FakeDocumentRepository repository;

	@Autowired
	private FakeChunkStore chunkStore;

	@Autowired
	private FakeEmbeddingClient embeddingClient;

	@Autowired
	private FakeChunkIndex chunkIndex;

	@Autowired
	private FakeSheetTableGateway sheetTableGateway;

	@Autowired
	private FakeExcelSheetStore excelSheetStore;

	@Autowired
	private VectorStorageService vectorStorageService;

	@MockitoBean
	private DocumentDeleteService documentDeleteService;

	@BeforeEach
	void resetBoundaries() {
		storage.reset();
		repository.reset();
		chunkStore.reset();
		embeddingClient.reset();
		chunkIndex.reset();
		sheetTableGateway.reset();
		excelSheetStore.reset();
	}

	@Test
	void deletedDocumentSkipsVectorStorage() {
		Document document = new Document();
		document.setId(1L);
		document.setStatus(DocumentStatus.CHUNKED.name());
		document.setDeletedAt(LocalDateTime.now());
		repository.documents.put(1L, document);
		chunkStore.rows.put(1L, List.of(leafChunk(1L)));

		vectorStorageService.store(1L);

		assertEquals(DocumentStatus.CHUNKED.name(), document.getStatus());
		assertTrue(chunkIndex.calls.isEmpty());
		assertTrue(embeddingClient.texts.isEmpty());
		assertTrue(chunkIndex.indexed.isEmpty());
	}

	@Test
	void inProgressDeletionCleansIndexedVectorsWithoutAdvancing() {
		Document document = new Document();
		document.setId(1L);
		document.setStatus(DocumentStatus.CHUNKED.name());
		document.setUpdatedAt(LocalDateTime.now());
		repository.documents.put(1L, document);
		chunkStore.rows.put(1L, List.of(leafChunk(1L)));
		embeddingClient.onEmbed = () -> repository.markDeleted(1L);

		vectorStorageService.store(1L);

		assertEquals(DocumentStatus.CHUNKED.name(), document.getStatus());
		assertTrue(document.getDeletedAt() != null);
		assertEquals(List.of("delete:1", "index:1", "delete:1"), chunkIndex.calls);
		assertTrue(chunkIndex.documentsWithVectors.isEmpty());
	}

	private DocumentChunk leafChunk(long documentId) {
		DocumentChunk chunk = new DocumentChunk();
		chunk.setId(1L);
		chunk.setDocumentId(documentId);
		chunk.setChunkLevel("LEAF");
		chunk.setChunkType("TEXT");
		chunk.setOrdinal(0);
		chunk.setSectionPath("笔记");
		chunk.setContent("正文第一句。");
		chunk.setCharCount(6);
		chunk.setContentHash("hash");
		return chunk;
	}

	@Test
	void chunkedDocumentIsVectorStoredAutomatically() {
		uploadMarkdown("# 笔记\n正文第一句。");

		assertEquals(DocumentStatus.VECTOR_STORED.name(), repository.documents.get(1L).getStatus());
		assertEquals(List.of("delete:1", "index:1"), chunkIndex.calls);
		assertEquals(List.of("笔记\n正文第一句。"), embeddingClient.texts);
		assertEquals("LEAF", chunkIndex.indexed.get(0).chunk().getChunkLevel());
		assertEquals(1L, chunkIndex.indexed.get(0).chunk().getDocumentId());
	}

	@Test
	void indexingFailureKeepsDocumentChunked() {
		chunkIndex.failure = new IllegalStateException("index unavailable");

		uploadMarkdown("# 笔记\n正文第一句。");

		assertEquals(DocumentStatus.CHUNKED.name(), repository.documents.get(1L).getStatus());
		assertTrue(chunkIndex.indexed.isEmpty());
	}

	@Test
	void onlyLeafChunksAreEmbedded() {
		StringBuilder markdown = new StringBuilder("# 安装\n");
		for (int i = 1; i <= 25; i++) {
			markdown.append("第").append(i).append("段：").append("这是一个用于测试分块的句子。".repeat(4)).append("\n\n");
		}

		uploadMarkdown(markdown.toString());

		List<DocumentChunk> rows = chunkStore.rows.get(1L);
		long leaves = rows.stream().filter(row -> "LEAF".equals(row.getChunkLevel())).count();
		long sections = rows.stream().filter(row -> "SECTION".equals(row.getChunkLevel())).count();
		assertTrue(sections > 0, "超长章节应产生父块");
		assertEquals(leaves, embeddingClient.texts.size());
		assertEquals(leaves, chunkIndex.indexed.size());
		assertEquals(DocumentStatus.VECTOR_STORED.name(), repository.documents.get(1L).getStatus());
	}

	@Test
	void twoSheetSpreadsheetIsConvertedChunkedAndVectorStored() {
		byte[] xlsx = ExcelFixtures.xlsx(
				ExcelFixtures.sheet(0, "销售",
						ExcelFixtures.row(ExcelFixtures.text("地区"), ExcelFixtures.text("达成率"),
								ExcelFixtures.text("金额")),
						ExcelFixtures.row(ExcelFixtures.text("华东"), ExcelFixtures.percent("0.125"),
								ExcelFixtures.thousands("1234"))),
				ExcelFixtures.sheet(1, "库存",
						ExcelFixtures.row(ExcelFixtures.text("商品"), ExcelFixtures.text("数量")),
						ExcelFixtures.row(ExcelFixtures.text("螺丝"), ExcelFixtures.number("100"))));
		upload("workbook.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx);

		assertEquals(DocumentStatus.VECTOR_STORED.name(), repository.documents.get(1L).getStatus());
		assertEquals("converted/1/excel.md", repository.documents.get(1L).getConvertedObjectKey());
		String markdown = new String(storage.objects.get("converted/1/excel.md"), StandardCharsets.UTF_8);
		assertTrue(markdown.contains("## 工作表：销售"));
		assertTrue(markdown.contains("## 工作表：库存"));
		assertTrue(markdown.contains("x1s0"));
		assertTrue(markdown.contains("x1s1"));

		List<DocumentChunk> rows = chunkStore.rows.get(1L);
		assertEquals(2, rows.size());
		assertEquals(List.of("工作表：销售", "工作表：库存"),
				rows.stream().map(DocumentChunk::getSectionPath).toList());
		assertTrue(rows.stream().allMatch(row -> "LEAF".equals(row.getChunkLevel())));
		assertEquals(2, embeddingClient.texts.size());
		assertEquals(2, chunkIndex.indexed.size());
		assertEquals(2, excelSheetStore.sheets.size());
	}

	@Test
	void spreadsheetWithNoStructuredSheetStaysUploaded() {
		byte[] xlsx = ExcelFixtures.xlsx(
				ExcelFixtures.sheet(0, "说明", ExcelFixtures.row(ExcelFixtures.text("本表由销售部维护"))),
				ExcelFixtures.sheet(1, "备注", ExcelFixtures.row(ExcelFixtures.text("仅供参考"))));
		upload("workbook.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx);

		Document document = repository.documents.get(1L);
		assertEquals(DocumentStatus.UPLOADED.name(), document.getStatus());
		assertNull(document.getConvertedObjectKey());
		assertTrue(storage.objects.keySet().stream().noneMatch(key -> key.startsWith("converted/")));
		assertTrue(chunkStore.rows.isEmpty());
		assertTrue(chunkIndex.indexed.isEmpty());
		assertEquals(2, excelSheetStore.sheets.size());
		assertTrue(excelSheetStore.sheets.stream().allMatch(sheet -> !sheet.ready()));
		assertTrue(excelSheetStore.sheets.stream()
			.allMatch(sheet -> sheet.evidence().startsWith("HEADER_NOT_FOUND")));
	}

	private void uploadMarkdown(String markdown) {
		upload("notes.md", "text/markdown", markdown.getBytes(StandardCharsets.UTF_8));
	}

	private void upload(String filename, String contentType, byte[] content) {
		try {
			mvc.perform(multipart("/api/documents")
					.file(new MockMultipartFile("file", filename, contentType, content)))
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
		FakeChunkStore chunkStore(FakeDocumentRepository documentRepository) {
			return new FakeChunkStore(documentRepository);
		}

		@Bean
		FakeEmbeddingClient embeddingClient() {
			return new FakeEmbeddingClient();
		}

		@Bean
		FakeChunkIndex chunkIndex() {
			return new FakeChunkIndex();
		}

		@Bean
		FakeSheetTableGateway sheetTableGateway() {
			return new FakeSheetTableGateway();
		}

		@Bean
		FakeExcelSheetStore excelSheetStore() {
			return new FakeExcelSheetStore();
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

		@Override
		public ConversionResult convert(ConversionRequest request) {
			return new ConversionResult("# 转换结果\n".getBytes(StandardCharsets.UTF_8), List.of());
		}
	}

	static class FakeChunkStore implements ChunkStore {

		final Map<Long, List<DocumentChunk>> rows = new LinkedHashMap<>();
		final FakeDocumentRepository documents;

		FakeChunkStore(FakeDocumentRepository documents) {
			this.documents = documents;
		}

		@Override
		public boolean replaceAndMarkChunked(long documentId, List<ChunkDraft> drafts) {
			if (!documents.markChunked(documentId)) {
				return false;
			}
			List<DocumentChunk> chunks = new ArrayList<>();
			Map<Integer, Long> ids = new HashMap<>();
			for (int index = 0; index < drafts.size(); index++) {
				ChunkDraft draft = drafts.get(index);
				DocumentChunk chunk = new DocumentChunk();
				chunk.setId((long) (index + 1));
				chunk.setDocumentId(documentId);
				chunk.setParentId(draft.parentIndex() == null ? null : ids.get(draft.parentIndex()));
				chunk.setChunkLevel(draft.level().name());
				chunk.setChunkType(draft.type().name());
				chunk.setOrdinal(index);
				chunk.setSectionPath(draft.sectionPath());
				chunk.setContent(draft.content());
				chunk.setCharCount(draft.content().codePointCount(0, draft.content().length()));
				ids.put(index, chunk.getId());
				chunks.add(chunk);
			}
			rows.put(documentId, chunks);
			return true;
		}

		@Override
		public List<DocumentChunk> findLeaves(long documentId) {
			return rows.getOrDefault(documentId, List.of())
				.stream()
				.filter(chunk -> "LEAF".equals(chunk.getChunkLevel()))
				.toList();
		}

		@Override
		public void deleteByDocument(long documentId) {
			rows.remove(documentId);
		}

		void reset() {
			rows.clear();
		}
	}

	static class FakeEmbeddingClient implements EmbeddingClient {

		final List<String> texts = new ArrayList<>();
		Runnable onEmbed;

		@Override
		public List<float[]> embed(List<String> batch) {
			if (onEmbed != null) {
				onEmbed.run();
			}
			texts.addAll(batch);
			List<float[]> vectors = new ArrayList<>(batch.size());
			for (int i = 0; i < batch.size(); i++) {
				float[] vector = new float[1024];
				vector[0] = 1f;
				vectors.add(vector);
			}
			return vectors;
		}

		void reset() {
			texts.clear();
			onEmbed = null;
		}
	}

	static class FakeChunkIndex implements ChunkIndex {

		final List<String> calls = new ArrayList<>();
		final List<ChunkVector> indexed = new ArrayList<>();
		final java.util.Set<Long> documentsWithVectors = new java.util.LinkedHashSet<>();
		RuntimeException failure;

		@Override
		public void ensureIndex() {
		}

		@Override
		public void deleteByDocument(long documentId) {
			calls.add("delete:" + documentId);
			if (failure != null) {
				throw failure;
			}
			documentsWithVectors.remove(documentId);
		}

		@Override
		public void index(List<ChunkVector> vectors) {
			calls.add("index:" + vectors.size());
			if (failure != null) {
				throw failure;
			}
			for (ChunkVector vector : vectors) {
				documentsWithVectors.add(vector.chunk().getDocumentId());
			}
			indexed.addAll(vectors);
		}

		void reset() {
			calls.clear();
			indexed.clear();
			documentsWithVectors.clear();
			failure = null;
		}
	}

	static class FakeSheetTableGateway implements SheetTableGateway {

		final List<String> calls = new ArrayList<>();

		@Override
		public void drop(String tableName) {
			calls.add("drop:" + tableName);
		}

		@Override
		public void create(String tableName, int columnCount) {
			calls.add("create:" + tableName + ":" + columnCount);
		}

		@Override
		public void insert(String tableName, int columnCount, List<Object[]> rows) {
			calls.add("insert:" + tableName + ":" + rows.size());
		}

		void reset() {
			calls.clear();
		}
	}

	static class FakeExcelSheetStore implements ExcelSheetStore {

		List<SheetRecord> sheets = new ArrayList<>();

		@Override
		public List<String> tableNames(long documentId) {
			return sheets.stream()
				.map(SheetRecord::tableName)
				.filter(Objects::nonNull)
				.toList();
		}

		@Override
		public void replaceAll(long documentId, List<SheetRecord> sheets) {
			this.sheets = List.copyOf(sheets);
		}

		@Override
		public void deleteByDocument(long documentId) {
			sheets = List.of();
		}

		void reset() {
			sheets = new ArrayList<>();
		}
	}
}
