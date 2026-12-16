package cn.gzhu.know.conversion.engine;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import cn.gzhu.know.conversion.service.ConversionService;
import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.exception.ObjectStorageException;
import cn.gzhu.know.document.repository.DocumentRepository;
import cn.gzhu.know.document.storage.ObjectStorage;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 转换产物的自洽性：Markdown 里引用的图片必须能在存储里按相对路径取到。
 * 走真实 MineruDocumentConverter 的 zip 处理路径，只把 MinerU 在线 API 换成本地桩。
 */
class MineruImageFidelityTest {

	private static final byte[] IMAGE_BYTES = "fake-jpeg-payload".getBytes(StandardCharsets.UTF_8);
	private static final String IMAGE_ENTRY = "images/2ab73c77cc10c56bcff854d803f169ed695564eadfdbfedd9c0deb3be2f5b11a.jpg";
	private static final String MARKDOWN = "# 手册\n\n正文第一段。\n\n![](" + IMAGE_ENTRY + ")\n\n正文第二段。\n";
	private static final Pattern IMAGE_REF = Pattern.compile("!\\[[^\\]]*]\\(([^)]+)\\)");

	@Test
	void markdownReferencesResolveToStoredObjects() throws Exception {
		assertReferencesResolve(archive(""), false);
	}

	@Test
	void nestedArchiveLayoutKeepsImageReferencesResolvable() throws Exception {
		assertReferencesResolve(archive("362f0d5f/"), false);
	}

	@Test
	void pollWithoutExtractResultIsTreatedAsPending() throws Exception {
		assertReferencesResolve(archive(""), true);
	}

	@Test
	void zipDownloadFollowsRedirect() throws Exception {
		assertReferencesResolve(archive(""), false, true);
	}

	private void assertReferencesResolve(byte[] archive, boolean pendingFirstPoll) throws Exception {
		assertReferencesResolve(archive, pendingFirstPoll, false);
	}

	private void assertReferencesResolve(byte[] archive, boolean pendingFirstPoll, boolean redirectZip) throws Exception {
		HttpServer mineru = mineruStub(archive, pendingFirstPoll, redirectZip);
		mineru.start();
		try {
			String baseUrl = "http://localhost:" + mineru.getAddress().getPort();
			MineruDocumentConverter converter = new MineruDocumentConverter("test-token", baseUrl, "pipeline", 10, 1);
			FakeObjectStorage storage = new FakeObjectStorage();
			storage.objects.put("documents/1/manual.pdf", "%PDF-1.7\n/Type /Page\n%%EOF".getBytes(StandardCharsets.UTF_8));
			FakeDocumentRepository repository = new FakeDocumentRepository(document());
			new ConversionService(storage, repository, converter, request -> Optional.empty(),
					new cn.gzhu.know.excel.ExcelSheetStore() {
						@Override
						public java.util.List<String> tableNames(long documentId) {
							return java.util.List.of();
						}

						@Override
						public void replaceAll(long documentId, java.util.List<cn.gzhu.know.excel.SheetRecord> sheets) {
						}

						@Override
						public void deleteByDocument(long documentId) {
						}
					},
					new cn.gzhu.know.excel.SheetTableGateway() {
						@Override
						public void drop(String tableName) {
						}

						@Override
						public void create(String tableName, int columnCount) {
						}

						@Override
						public void insert(String tableName, int columnCount, java.util.List<Object[]> rows) {
						}
					}, event -> { }, "bucket")
				.convert(1L);

			Document converted = repository.documents.get(1L);
			assertNotNull(converted.getConvertedObjectKey(), "转换没有回填 converted_object_key");
			String markdownKey = converted.getConvertedObjectKey();
			String markdown = new String(storage.objects.get(markdownKey), StandardCharsets.UTF_8);

			Matcher refs = IMAGE_REF.matcher(markdown);
			int seen = 0;
			while (refs.find()) {
				seen++;
				String target = resolve(markdownKey, refs.group(1));
				assertTrue(storage.objects.containsKey(target), "Markdown 引用的图片没有落到存储: " + target);
			}
			assertTrue(seen > 0, "样本 Markdown 里应当有图片引用");
			assertTrue(storage.objects.keySet().stream().noneMatch(key -> key.endsWith(".json")),
					"zip 里的全文 JSON 不应成为转换产物");
		}
		finally {
			mineru.stop(0);
		}
	}

	private static String resolve(String markdownKey, String reference) {
		String base = markdownKey.substring(0, markdownKey.lastIndexOf('/') + 1);
		String cleaned = reference.startsWith("./") ? reference.substring(2) : reference;
		return base + cleaned;
	}

	private static byte[] archive(String prefix) throws IOException {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(buffer)) {
			zip.putNextEntry(new ZipEntry(prefix + "full.md"));
			zip.write(MARKDOWN.getBytes(StandardCharsets.UTF_8));
			zip.closeEntry();
			zip.putNextEntry(new ZipEntry(prefix + "images/"));
			zip.closeEntry();
			zip.putNextEntry(new ZipEntry(prefix + IMAGE_ENTRY));
			zip.write(IMAGE_BYTES);
			zip.closeEntry();
			zip.putNextEntry(new ZipEntry(prefix + "manual_middle.json"));
			zip.write("{}".getBytes(StandardCharsets.UTF_8));
			zip.closeEntry();
		}
		return buffer.toByteArray();
	}

	private static HttpServer mineruStub(byte[] archive, boolean pendingFirstPoll, boolean redirectZip)
			throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		String base = "http://127.0.0.1:" + server.getAddress().getPort();
		AtomicInteger polls = new AtomicInteger();
		server.createContext("/api/v4/file-urls/batch", exchange -> {
			String body = "{\"code\":0,\"data\":{\"batch_id\":\"batch-1\",\"file_urls\":[\"" + base + "/put/0\"]}}";
			respond(exchange, 200, body.getBytes(StandardCharsets.UTF_8));
		});
		server.createContext("/put/0", exchange -> {
			exchange.getRequestBody().readAllBytes();
			respond(exchange, 200, new byte[0]);
		});
		server.createContext("/api/v4/extract-results/batch/batch-1", exchange -> {
			if (pendingFirstPoll && polls.getAndIncrement() == 0) {
				respond(exchange, 200, "{\"code\":0,\"data\":null}".getBytes(StandardCharsets.UTF_8));
				return;
			}
			String body = "{\"code\":0,\"data\":{\"extract_result\":[{\"data_id\":\"part-1\",\"state\":\"done\","
					+ "\"full_zip_url\":\"" + base + "/archive.zip\"}]}}";
			respond(exchange, 200, body.getBytes(StandardCharsets.UTF_8));
		});
		server.createContext("/archive.zip", exchange -> {
			if (redirectZip) {
				exchange.getResponseHeaders().add("Location", base + "/archive-real.zip");
				respond(exchange, 302, new byte[0]);
				return;
			}
			respond(exchange, 200, archive);
		});
		server.createContext("/archive-real.zip", exchange -> respond(exchange, 200, archive));
		return server;
	}

	private static void respond(HttpExchange exchange, int status, byte[] body) throws IOException {
		exchange.sendResponseHeaders(status, body.length);
		try (OutputStream output = exchange.getResponseBody()) {
			output.write(body);
		}
	}

	private static Document document() {
		Document document = new Document();
		document.setId(1L);
		document.setOriginalFilename("manual.pdf");
		document.setObjectKey("documents/1/manual.pdf");
		document.setExtension("pdf");
		document.setStatus("UPLOADED");
		document.setCreatedAt(LocalDateTime.now());
		return document;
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

	}

	static class FakeDocumentRepository implements DocumentRepository {

		final Map<Long, Document> documents = new LinkedHashMap<>();

		FakeDocumentRepository(Document document) {
			documents.put(document.getId(), document);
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

	}
}
