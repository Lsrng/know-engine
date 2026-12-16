package cn.gzhu.know.flow;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import cn.gzhu.know.conversion.async.AsyncConversionTaskDispatcher;
import cn.gzhu.know.conversion.engine.ConversionAsset;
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
import cn.gzhu.know.document.service.DocumentUploadService;
import cn.gzhu.know.document.storage.ObjectStorage;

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
import org.springframework.core.task.TaskExecutor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentController.class)
@Import({DocumentUploadService.class, AsyncConversionTaskDispatcher.class, ConversionService.class,
		ConversionFlowTest.Boundaries.class})
class ConversionFlowTest {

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

	@BeforeEach
	void resetBoundaries() {
		storage.reset();
		repository.reset();
		converter.reset();
		excelConverter.reset();
	}

	@ParameterizedTest
	@ValueSource(strings = {"md", "txt"})
	void plainTextUploadIsConvertedInPlaceWithoutNewObject(String extension) throws Exception {
		byte[] content = "# 笔记\n正文".getBytes(StandardCharsets.UTF_8);
		String contentType = "md".equals(extension) ? "text/markdown" : "text/plain; charset=UTF-8";

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "notes." + extension, contentType, content)))
			.andExpect(status().isOk());

		Document document = repository.documents.get(1L);
		String originalKey = document.getObjectKey();
		assertTrue(originalKey.startsWith("documents/"));
		assertTrue(originalKey.endsWith("/notes." + extension));
		assertArrayEquals(content, storage.objects.get(originalKey));
		assertEquals(DocumentStatus.CONVERTED.name(), document.getStatus());
		assertEquals(originalKey, document.getConvertedObjectKey());
		assertEquals(0, storage.objects.keySet().stream().filter(key -> key.startsWith("converted/")).count());
	}

	@Test
	void spreadsheetUploadGetsExcelSummaryAndMetadata() throws Exception {
		byte[] content = ZIP_CONTENT;
		byte[] summary = "## 工作表：销售\n\n物理表名：`x1s0`".getBytes(StandardCharsets.UTF_8);
		excelConverter.result = Optional.of(new ConversionResult(summary, List.of()));

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "sheet.xlsx",
						"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", content)))
			.andExpect(status().isOk());

		Document document = repository.documents.get(1L);
		assertEquals(DocumentStatus.CONVERTED.name(), document.getStatus());
		assertEquals("converted/1/excel.md", document.getConvertedObjectKey());
		assertArrayEquals(summary, storage.objects.get("converted/1/excel.md"));
		assertEquals(1L, excelConverter.request.documentId());
		assertEquals("xlsx", excelConverter.request.extension());
		assertArrayEquals(content, excelConverter.request.content());
	}

	@Test
	void spreadsheetWithNoStructuredSheetStaysUploaded() throws Exception {
		byte[] content = ZIP_CONTENT;
		excelConverter.result = Optional.empty();

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "sheet.xlsx",
						"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", content)))
			.andExpect(status().isOk());

		Document document = repository.documents.get(1L);
		assertEquals(DocumentStatus.UPLOADED.name(), document.getStatus());
		assertNull(document.getConvertedObjectKey());
		assertEquals(0, storage.objects.keySet().stream().filter(key -> key.startsWith("converted/")).count());
	}

	@Test
	void failedSpreadsheetConversionKeepsDocumentUploaded() throws Exception {
		excelConverter.failure = new IllegalStateException("unreadable workbook");

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "sheet.xls", "application/vnd.ms-excel", OLE2_CONTENT)))
			.andExpect(status().isOk());

		assertEquals(DocumentStatus.UPLOADED.name(), repository.documents.get(1L).getStatus());
		assertNull(repository.documents.get(1L).getConvertedObjectKey());
	}

	@ParameterizedTest
	@MethodSource("binaryFormats")
	void binaryUploadGetsMarkdownObjectAndMetadata(String extension, String contentType) throws Exception {
		byte[] content = validBinaryContent(extension);

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "manual." + extension, contentType, content)))
			.andExpect(status().isOk());

		String convertedKey = "converted/1/manual." + extension + ".md";
		Document document = repository.documents.get(1L);
		assertTrue(document.getObjectKey().endsWith("/manual." + extension));
		assertArrayEquals(content, storage.objects.get(document.getObjectKey()));
		assertArrayEquals("# 转换结果\n".getBytes(StandardCharsets.UTF_8), storage.objects.get(convertedKey));
		assertEquals(DocumentStatus.CONVERTED.name(), document.getStatus());
		assertEquals(convertedKey, document.getConvertedObjectKey());
	}

	@Test
	void convertedAssetsAreStoredBesideMarkdown() throws Exception {
		byte[] image = "png-bytes".getBytes(StandardCharsets.UTF_8);
		converter.assets = List.of(new ConversionAsset("images/figure.png", image));

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "manual.pdf", "application/pdf", PDF)))
			.andExpect(status().isOk());

		assertArrayEquals(image, storage.objects.get("converted/1/images/figure.png"));
		Document document = repository.documents.get(1L);
		assertEquals(DocumentStatus.CONVERTED.name(), document.getStatus());
		assertEquals("converted/1/manual.pdf.md", document.getConvertedObjectKey());
	}

	@Test
	void failedConversionKeepsDocumentUploaded() throws Exception {
		converter.failure = new IllegalStateException("engine unavailable");

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isOk());

		Document document = repository.documents.get(1L);
		assertEquals(DocumentStatus.UPLOADED.name(), document.getStatus());
		assertNull(document.getConvertedObjectKey());
		assertEquals(0, storage.objects.keySet().stream().filter(key -> key.startsWith("converted/")).count());
	}

	private static final byte[] PDF = "%PDF-1.7\nknowledge\n%%EOF".getBytes(StandardCharsets.UTF_8);

	private static final byte[] OLE2_CONTENT = {
			(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1,
			's', 'p', 'r', 'e', 'a', 'd', 's', 'h', 'e', 'e', 't' };

	private static final byte[] ZIP_CONTENT = {
			'P', 'K', 0x03, 0x04, 's', 'p', 'r', 'e', 'a', 'd', 's', 'h', 'e', 'e', 't' };

	private static byte[] validBinaryContent(String extension) {
		return switch (extension) {
			case "pdf" -> PDF;
			case "doc" -> OLE2_CONTENT;
			case "docx" -> ZIP_CONTENT;
			default -> throw new IllegalArgumentException(extension);
		};
	}

	private static Stream<Arguments> binaryFormats() {
		return Stream.of(
				Arguments.of("pdf", "application/pdf"),
				Arguments.of("doc", "application/msword"),
				Arguments.of("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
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

		void reset() {
			documents.clear();
			nextId = 1;
		}
	}

	static class FakeDocumentConverter implements DocumentConverter {

		RuntimeException failure;

		List<ConversionAsset> assets = List.of();

		@Override
		public ConversionResult convert(ConversionRequest request) {
			if (failure != null) {
				throw failure;
			}
			return new ConversionResult("# 转换结果\n".getBytes(StandardCharsets.UTF_8), assets);
		}

		void reset() {
			failure = null;
			assets = List.of();
		}
	}

	static class FakeExcelConverter implements ExcelConverter {

		RuntimeException failure;

		Optional<ConversionResult> result = Optional.of(new ConversionResult("## 工作表：销售\n".getBytes(StandardCharsets.UTF_8), List.of()));

		ConversionRequest request;

		@Override
		public Optional<ConversionResult> convert(ConversionRequest request) {
			if (failure != null) {
				throw failure;
			}
			this.request = request;
			return result;
		}

		void reset() {
			failure = null;
			result = Optional.of(new ConversionResult("## 工作表：销售\n".getBytes(StandardCharsets.UTF_8), List.of()));
			request = null;
		}
	}
}
