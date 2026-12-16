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
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import cn.gzhu.know.conversion.async.ConversionTaskDispatcher;
import cn.gzhu.know.document.entity.Document;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentController.class)
@Import({DocumentUploadService.class, DocumentControllerTest.Boundaries.class})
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

	@BeforeEach
	void resetBoundaries() {
		storage.reset();
		repository.reset();
		dispatcher.reset();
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
		boolean failNextPut;
		boolean failNextDelete;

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

		void reset() {
			objects.clear();
			existsChecks.clear();
			conflictingKeys.clear();
			conflictsRemaining = 0;
			failNextPut = false;
			failNextDelete = false;
		}
	}

	static class FakeDocumentRepository implements DocumentRepository {

		final Map<Long, Document> documents = new LinkedHashMap<>();
		final List<String> deletedObjectKeys = new ArrayList<>();
		long nextId = 1;
		boolean failNextSave;
		boolean failAfterSave;
		boolean failNextDeleteByObjectKey;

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

		void reset() {
			documents.clear();
			deletedObjectKeys.clear();
			nextId = 1;
			failNextSave = false;
			failAfterSave = false;
			failNextDeleteByObjectKey = false;
		}
	}
}
