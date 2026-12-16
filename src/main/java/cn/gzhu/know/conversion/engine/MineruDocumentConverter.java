package cn.gzhu.know.conversion.engine;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import cn.gzhu.know.conversion.engine.ConversionFailureException.Reason;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "conversion.engine", havingValue = "mineru", matchIfMissing = true)
public class MineruDocumentConverter implements DocumentConverter {

	private static final Logger log = LoggerFactory.getLogger(MineruDocumentConverter.class);

	private static final Pattern PDF_PAGE = Pattern.compile("/Type\\s*/Page\\b");
	private static final int PAGE_LIMIT = 200;

	private final String token;
	private final String baseUrl;
	private final String modelVersion;
	private final Duration requestTimeout;
	private final Duration pollInterval;
	private final HttpClient client = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(30))
		.followRedirects(HttpClient.Redirect.NORMAL)
		.build();
	private final ObjectMapper mapper = new ObjectMapper();

	public MineruDocumentConverter(@Value("${mineru.api-token:}") String token,
			@Value("${mineru.base-url:https://mineru.net}") String baseUrl,
			@Value("${mineru.model-version:pipeline}") String modelVersion,
			@Value("${mineru.request-timeout-seconds:2400}") long requestTimeoutSeconds,
			@Value("${mineru.poll-interval-seconds:5}") long pollIntervalSeconds) {
		this.token = token;
		this.baseUrl = baseUrl.replaceAll("/$", "");
		this.modelVersion = modelVersion;
		this.requestTimeout = Duration.ofSeconds(requestTimeoutSeconds);
		this.pollInterval = Duration.ofSeconds(pollIntervalSeconds);
	}

	@PostConstruct
	void checkTokenConfigured() {
		if (token.isBlank()) {
			log.error("MinerU token 未配置，pdf/doc/docx 转换将全部失败: TOKEN_MISSING");
		}
	}

	@Override
	public ConversionResult convert(ConversionRequest request) {
		if (token.isBlank()) {
			throw new ConversionFailureException(Reason.TOKEN_MISSING, "MinerU token is not configured");
		}
		List<String> ranges = pageRanges(request.content(), request.extension());
		JsonNode submitted = postJson("/api/v4/file-urls/batch", submission(request, ranges));
		JsonNode data = requireData(submitted);
		String batchId = data.path("batch_id").asText();
		JsonNode uploadUrls = data.path("file_urls");
		if (batchId.isBlank() || !uploadUrls.isArray() || uploadUrls.size() != ranges.size()) {
			throw new ConversionFailureException(Reason.SUBMISSION_REJECTED, "unexpected MinerU submission response");
		}
		for (int i = 0; i < ranges.size(); i++) {
			upload(uploadUrls.get(i).asText(), request.content());
		}

		Map<String, String> archives = awaitArchives(batchId, ranges.size());
		StringBuilder markdown = new StringBuilder();
		List<ConversionAsset> assets = new ArrayList<>();
		for (int i = 0; i < ranges.size(); i++) {
			if (markdown.length() > 0) {
				markdown.append("\n\n");
			}
			ConversionResult part = extract(download(archives.get(partId(i))));
			markdown.append(new String(part.markdown(), StandardCharsets.UTF_8));
			assets.addAll(part.assets());
		}
		return new ConversionResult(markdown.toString().getBytes(StandardCharsets.UTF_8), assets);
	}

	private ObjectNode submission(ConversionRequest request, List<String> ranges) {
		ObjectNode body = mapper.createObjectNode();
		ArrayNode files = body.putArray("files");
		for (int i = 0; i < ranges.size(); i++) {
			ObjectNode file = files.addObject();
			file.put("name", request.originalFilename());
			file.put("data_id", partId(i));
			if (!ranges.get(i).isBlank()) {
				file.put("page_ranges", ranges.get(i));
			}
		}
		body.put("model_version", modelVersion);
		body.put("enable_formula", true);
		body.put("enable_table", true);
		body.put("language", "ch");
		return body;
	}

	private List<String> pageRanges(byte[] content, String extension) {
		if (!"pdf".equals(extension.toLowerCase(Locale.ROOT))) {
			return List.of("");
		}
		Matcher matcher = PDF_PAGE.matcher(new String(content, StandardCharsets.ISO_8859_1));
		int pages = 0;
		while (matcher.find()) {
			pages++;
		}
		if (pages <= PAGE_LIMIT) {
			return List.of("");
		}
		List<String> ranges = new ArrayList<>();
		for (int start = 1; start <= pages; start += PAGE_LIMIT) {
			ranges.add(start + "-" + Math.min(pages, start + PAGE_LIMIT - 1));
		}
		return ranges;
	}

	private String partId(int index) {
		return "part-" + (index + 1);
	}

	private void upload(String uploadUrl, byte[] content) {
		HttpRequest request = HttpRequest.newBuilder(URI.create(uploadUrl))
			.timeout(requestTimeout)
			.PUT(HttpRequest.BodyPublishers.ofByteArray(content))
			.build();
		send(request, HttpResponse.BodyHandlers.discarding(), Reason.UPLOAD_FAILED);
	}

	private Map<String, String> awaitArchives(String batchId, int expected) {
		long deadline = System.nanoTime() + requestTimeout.toNanos();
		while (System.nanoTime() < deadline) {
			JsonNode result = getJson("/api/v4/extract-results/batch/" + batchId);
			JsonNode entries = result.path("data").path("extract_result");
			// 任务刚建立时 extract_result 可能还不存在，当作"尚未就绪"继续轮询，而不是当作失败。
			Map<String, String> archives = new LinkedHashMap<>();
			if (entries.isArray()) {
				for (JsonNode entry : entries) {
					String state = entry.path("state").asText();
					if ("done".equals(state)) {
						String id = entry.path("data_id").asText();
						String url = entry.path("full_zip_url").asText();
						if (!id.isBlank() && !url.isBlank()) {
							archives.put(id, url);
						}
					}
					else if ("failed".equals(state)) {
						throw new ConversionFailureException(Reason.EXTRACTION_FAILED, "state=failed",
								"MinerU extraction failed");
					}
				}
				if (archives.size() == expected) {
					return archives;
				}
			}
			try {
				Thread.sleep(pollInterval.toMillis());
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new ConversionFailureException(Reason.REQUEST_FAILED, "MinerU polling interrupted", ex);
			}
		}
		throw new ConversionFailureException(Reason.TIMED_OUT, "MinerU extraction timed out after " + requestTimeout);
	}

	private byte[] download(String url) {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(requestTimeout).GET().build();
		return send(request, HttpResponse.BodyHandlers.ofByteArray(), Reason.REQUEST_FAILED).body();
	}

	/**
	 * MinerU 的 zip 里除了 full.md 还有全文 JSON、版面 PDF 等条目，只有 Markdown 与它
	 * 相对引用的 {@code images/} 目录属于转换产物；其余条目解析成本高、下游用不上，直接丢弃。
	 */
	private ConversionResult extract(byte[] archive) {
		String markdownEntry = findMarkdownEntry(archive);
		String prefix = markdownEntry.substring(0, markdownEntry.lastIndexOf('/') + 1);
		byte[] markdown = null;
		List<ConversionAsset> assets = new ArrayList<>();
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null) {
				String name = entry.getName();
				if (name.equals(markdownEntry)) {
					markdown = zip.readAllBytes();
				}
				else if (!name.endsWith("/") && name.startsWith(prefix + "images/")) {
					assets.add(new ConversionAsset(name.substring(prefix.length()), zip.readAllBytes()));
				}
			}
		}
		catch (Exception ex) {
			throw new ConversionFailureException(Reason.ARCHIVE_INVALID, "cannot read MinerU archive", ex);
		}
		if (markdown == null) {
			throw new ConversionFailureException(Reason.ARCHIVE_INVALID, "MinerU archive has no markdown");
		}
		return new ConversionResult(markdown, assets);
	}

	private String findMarkdownEntry(byte[] archive) {
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null) {
				String name = entry.getName();
				if (name.equals("full.md") || name.endsWith("/full.md")) {
					return name;
				}
			}
		}
		catch (Exception ex) {
			throw new ConversionFailureException(Reason.ARCHIVE_INVALID, "cannot read MinerU archive", ex);
		}
		throw new ConversionFailureException(Reason.ARCHIVE_INVALID, "MinerU archive has no markdown");
	}

	private JsonNode postJson(String path, ObjectNode body) {
		HttpRequest request;
		try {
			request = authorized(path)
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8))
				.build();
		}
		catch (JsonProcessingException ex) {
			throw new ConversionFailureException(Reason.REQUEST_FAILED, "cannot build MinerU request", ex);
		}
		return readJson(request, Reason.SUBMISSION_REJECTED);
	}

	private JsonNode getJson(String path) {
		return readJson(authorized(path).GET().build(), Reason.REQUEST_FAILED);
	}

	private HttpRequest.Builder authorized(String path) {
		return HttpRequest.newBuilder(URI.create(baseUrl + path))
			.timeout(requestTimeout)
			.header("Accept", "*/*")
			.header("Authorization", "Bearer " + token);
	}

	private JsonNode readJson(HttpRequest request, Reason failure) {
		JsonNode response = parse(send(request, HttpResponse.BodyHandlers.ofString(), failure).body());
		int code = response.path("code").asInt(-1);
		if (code != 0) {
			throw new ConversionFailureException(failure, "code=" + code, "MinerU request rejected");
		}
		return response;
	}

	private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler, Reason failure) {
		try {
			HttpResponse<T> response = client.send(request, handler);
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				throw new ConversionFailureException(failure, "status=" + response.statusCode(),
						"MinerU request failed with status " + response.statusCode());
			}
			return response;
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new ConversionFailureException(failure, "MinerU request interrupted", ex);
		}
		catch (java.io.IOException ex) {
			throw new ConversionFailureException(failure, ex.getClass().getSimpleName(), "MinerU request failed", ex);
		}
	}

	private JsonNode parse(String body) {
		try {
			return mapper.readTree(body);
		}
		catch (Exception ex) {
			throw new ConversionFailureException(Reason.REQUEST_FAILED, "unexpected MinerU response", ex);
		}
	}

	private JsonNode requireData(JsonNode response) {
		JsonNode data = response.path("data");
		if (!data.isObject()) {
			throw new ConversionFailureException(Reason.REQUEST_FAILED, "unexpected MinerU response");
		}
		return data;
	}
}
