package cn.gzhu.know.document;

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
import java.util.Optional;

import cn.gzhu.know.chunk.AsyncChunkingTaskDispatcher;
import cn.gzhu.know.chunk.ChunkDraft;
import cn.gzhu.know.chunk.ChunkStore;
import cn.gzhu.know.chunk.ChunkingService;
import cn.gzhu.know.chunk.ChunkingTrigger;
import cn.gzhu.know.chunk.DocumentChunk;
import cn.gzhu.know.chunk.MarkdownChunkSplitter;
import cn.gzhu.know.conversion.AsyncConversionTaskDispatcher;
import cn.gzhu.know.conversion.ConversionRequest;
import cn.gzhu.know.conversion.ConversionResult;
import cn.gzhu.know.conversion.ConversionService;
import cn.gzhu.know.conversion.DocumentConverter;
import cn.gzhu.know.vector.AsyncVectorStorageTaskDispatcher;
import cn.gzhu.know.vector.ChunkIndex;
import cn.gzhu.know.vector.ChunkVector;
import cn.gzhu.know.vector.EmbeddingClient;
import cn.gzhu.know.vector.VectorStorageService;
import cn.gzhu.know.vector.VectorStorageTrigger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentController.class)
@Import({DocumentUploadService.class, AsyncConversionTaskDispatcher.class, ConversionService.class,
		ChunkingTrigger.class, AsyncChunkingTaskDispatcher.class, ChunkingService.class, MarkdownChunkSplitter.class,
		VectorStorageTrigger.class, AsyncVectorStorageTaskDispatcher.class, VectorStorageService.class,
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

	@BeforeEach
	void resetBoundaries() {
		storage.reset();
		repository.reset();
		chunkStore.reset();
		embeddingClient.reset();
		chunkIndex.reset();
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
	}

	static class FakeObjectStorage implements ObjectStorage {

		final Map<String, byte[]> objects = new LinkedHashMap<>();

		@Override
		public void ensureBucket(String bucket) {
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

		void reset() {
			objects.clear();
		}
	}

	static class FakeDocumentRepository implements DocumentRepository {

		final Map<Long, Document> documents = new LinkedHashMap<>();
		long nextId = 1;

		@Override
		public long nextId() {
			return nextId++;
		}

		@Override
		public void releaseId(long id) {
		}

		@Override
		public void save(Document document) {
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
		public void replaceAndMarkChunked(long documentId, List<ChunkDraft> drafts) {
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
			Document document = documents.documents.get(documentId);
			document.setStatus(DocumentStatus.CHUNKED.name());
			document.setUpdatedAt(LocalDateTime.now());
			documents.update(document);
		}

		@Override
		public List<DocumentChunk> findLeaves(long documentId) {
			return rows.getOrDefault(documentId, List.of())
				.stream()
				.filter(chunk -> "LEAF".equals(chunk.getChunkLevel()))
				.toList();
		}

		void reset() {
			rows.clear();
		}
	}

	static class FakeEmbeddingClient implements EmbeddingClient {

		final List<String> texts = new ArrayList<>();

		@Override
		public List<float[]> embed(List<String> batch) {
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
		}
	}

	static class FakeChunkIndex implements ChunkIndex {

		final List<String> calls = new ArrayList<>();
		final List<ChunkVector> indexed = new ArrayList<>();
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
		}

		@Override
		public void index(List<ChunkVector> vectors) {
			calls.add("index:" + vectors.size());
			if (failure != null) {
				throw failure;
			}
			indexed.addAll(vectors);
		}

		void reset() {
			calls.clear();
			indexed.clear();
			failure = null;
		}
	}
}
