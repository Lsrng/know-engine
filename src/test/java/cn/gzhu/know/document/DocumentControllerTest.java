package cn.gzhu.know.document;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import cn.gzhu.know.conversion.ConversionTaskDispatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentController.class)
@Import({DocumentUploadService.class, DocumentControllerTest.Boundaries.class})
class DocumentControllerTest {

	private static final byte[] PDF = "%PDF-1.7\nknowledge\n%%EOF".getBytes(StandardCharsets.UTF_8);

	@Autowired
	private MockMvc mvc;

	@Autowired
	private FakeObjectStorage storage;

	@Autowired
	private FakeDocumentRepository repository;

	@BeforeEach
	void resetBoundaries() {
		storage.reset();
		repository.reset();
	}

	@Test
	void uploadsPdfAndKeepsOriginalWithMetadata() throws Exception {
		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.documentId").value(1))
			.andExpect(jsonPath("$.status").value("UPLOADED"));

		assertArrayEquals(PDF, storage.objects.get("documents/1/report.pdf"));

		Document saved = repository.documents.get(1L);
		assertNotNull(saved);
		assertEquals("report.pdf", saved.getOriginalFilename());
		assertEquals("documents/1/report.pdf", saved.getObjectKey());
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
		byte[] content = ("content-" + extension).getBytes(StandardCharsets.UTF_8);

		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "sample." + extension, contentType, content)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.documentId").value(1))
			.andExpect(jsonPath("$.status").value("UPLOADED"));

		assertArrayEquals(content, storage.objects.get("documents/1/sample." + extension));
		assertEquals(extension, repository.documents.get(1L).getExtension());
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
		assertEquals(Set.of(1L), repository.releasedIds);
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
		assertEquals(Set.of(1L), repository.releasedIds);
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
		assertEquals(Set.of(1L), repository.releasedIds);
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

		assertArrayEquals(PDF, storage.objects.get("documents/1/report.pdf"));
		assertArrayEquals(PDF, storage.objects.get("documents/2/report.pdf"));
		assertEquals(2, repository.documents.size());
	}

	@Test
	void sanitizesObjectKeyButKeepsOriginalFilenameInMetadata() throws Exception {
		mvc.perform(multipart("/api/documents")
				.file(new MockMultipartFile("file", "../../report 2024?.pdf", "application/pdf", PDF)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.documentId").value(1));

		assertArrayEquals(PDF, storage.objects.get("documents/1/report_2024_.pdf"));
		Document saved = repository.documents.get(1L);
		assertEquals("../../report 2024?.pdf", saved.getOriginalFilename());
		assertEquals("documents/1/report_2024_.pdf", saved.getObjectKey());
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
		ConversionTaskDispatcher conversionTaskDispatcher() {
			return documentId -> { };
		}
	}

	static class FakeObjectStorage implements ObjectStorage {

		final Map<String, byte[]> objects = new LinkedHashMap<>();
		boolean failNextPut;

		@Override
		public void ensureBucket(String bucket) {
		}

		@Override
		public void put(String bucket, String key, InputStream content, long size, String contentType) {
			if (failNextPut) {
				failNextPut = false;
				throw new ObjectStorageException("object storage unavailable");
			}
			try (InputStream input = content) {
				objects.put(key, input.readAllBytes());
			} catch (IOException ex) {
				throw new ObjectStorageException("cannot read upload", ex);
			}
		}

		@Override
		public InputStream get(String bucket, String key) {
			return new ByteArrayInputStream(objects.get(key));
		}

		@Override
		public void delete(String bucket, String key) {
			objects.remove(key);
		}

		void reset() {
			objects.clear();
			failNextPut = false;
		}
	}

	static class FakeDocumentRepository implements DocumentRepository {

		final Map<Long, Document> documents = new LinkedHashMap<>();
		final Set<Long> allocatedIds = new LinkedHashSet<>();
		final Set<Long> releasedIds = new LinkedHashSet<>();
		long nextId = 1;
		boolean failNextSave;
		boolean failAfterSave;

		@Override
		public long nextId() {
			long id = nextId++;
			allocatedIds.add(id);
			return id;
		}

		@Override
		public void releaseId(long id) {
			releasedIds.add(id);
		}

		@Override
		public void save(Document document) {
			if (failNextSave) {
				failNextSave = false;
				throw new IllegalStateException("database unavailable");
			}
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

		void reset() {
			documents.clear();
			allocatedIds.clear();
			releasedIds.clear();
			nextId = 1;
			failNextSave = false;
			failAfterSave = false;
		}
	}
}
