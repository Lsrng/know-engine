package cn.gzhu.know.vector.embedding;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class JinaEmbeddingClient implements EmbeddingClient {

	private static final Logger log = LoggerFactory.getLogger(JinaEmbeddingClient.class);

	private final HttpClient client;

	private final ObjectMapper mapper = new ObjectMapper();

	private final String apiKey;

	private final String baseUrl;

	private final String model;

	private final int dimensions;

	private final int batchSize;

	public JinaEmbeddingClient(@Value("${jina.api-key:}") String apiKey,
			@Value("${jina.base-url:https://api.jina.ai}") String baseUrl,
			@Value("${jina.model:jina-embeddings-v5-omni-small}") String model,
			@Value("${jina.dimensions:1024}") int dimensions,
			@Value("${jina.batch-size:10}") int batchSize,
			@Value("${jina.proxy-host:}") String proxyHost,
			@Value("${jina.proxy-port:0}") int proxyPort) {
		this.apiKey = apiKey;
		this.baseUrl = baseUrl;
		this.model = model;
		this.dimensions = dimensions;
		this.batchSize = batchSize;
		HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5));
		if (proxyHost != null && !proxyHost.isBlank() && proxyPort > 0) {
			builder.proxy(ProxySelector.of(new InetSocketAddress(proxyHost, proxyPort)));
		}
		this.client = builder.build();
	}

	@Override
	public List<float[]> embed(List<String> texts) {
		if (apiKey == null || apiKey.isBlank()) {
			throw new IllegalStateException("JINA_API_KEY is not configured");
		}
		if (texts.isEmpty()) {
			return List.of();
		}
		List<float[]> vectors = new ArrayList<>(texts.size());
		for (int from = 0; from < texts.size(); from += batchSize) {
			int to = Math.min(from + batchSize, texts.size());
			vectors.addAll(request(texts.subList(from, to)));
		}
		return vectors;
	}

	private List<float[]> request(List<String> texts) {
		ObjectNode body = mapper.createObjectNode();
		body.put("model", model);
		body.put("task", "retrieval.passage");
		body.put("dimensions", dimensions);
		body.put("normalized", true);
		ArrayNode input = body.putArray("input");
		texts.forEach(input::add);

		HttpRequest request;
		try {
			request = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/embeddings"))
				.timeout(Duration.ofSeconds(60))
				.header("Content-Type", "application/json")
				.header("Authorization", "Bearer " + apiKey)
				.POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8))
				.build();
		}
		catch (JsonProcessingException ex) {
			throw new IllegalStateException("cannot build embedding request", ex);
		}

		HttpResponse<String> response;
		try {
			response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		}
		catch (IOException ex) {
			throw new IllegalStateException("embedding request failed", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("embedding request interrupted", ex);
		}
		if (response.statusCode() / 100 != 2) {
			log.warn("嵌入请求被拒绝: status={}", response.statusCode());
			throw new IllegalStateException("embedding request rejected: " + response.statusCode());
		}
		return parse(response.body(), texts.size());
	}

	private List<float[]> parse(String body, int expected) {
		JsonNode root;
		try {
			root = mapper.readTree(body);
		}
		catch (JsonProcessingException ex) {
			throw new IllegalStateException("cannot parse embedding response", ex);
		}
		JsonNode data = root.path("data");
		if (!data.isArray() || data.size() != expected) {
			throw new IllegalStateException("embedding response size mismatch");
		}
		float[][] ordered = new float[expected][];
		for (JsonNode item : data) {
			int index = item.path("index").asInt(-1);
			JsonNode embedding = item.path("embedding");
			if (index < 0 || index >= expected || !embedding.isArray() || embedding.isEmpty()) {
				throw new IllegalStateException("embedding response malformed");
			}
			if (embedding.size() != dimensions) {
				throw new IllegalStateException("embedding dimension mismatch");
			}
			float[] vector = new float[embedding.size()];
			for (int i = 0; i < vector.length; i++) {
				vector[i] = (float) embedding.get(i).asDouble();
			}
			ordered[index] = vector;
		}
		for (float[] vector : ordered) {
			if (vector == null) {
				throw new IllegalStateException("embedding response incomplete");
			}
		}
		return Arrays.asList(ordered);
	}
}
