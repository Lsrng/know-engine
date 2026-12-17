package cn.gzhu.know.vector.index;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

import cn.gzhu.know.chunk.model.DocumentChunk;
import cn.gzhu.know.vector.model.ChunkVector;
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
public class ElasticsearchChunkIndex implements ChunkIndex {

	private static final Logger log = LoggerFactory.getLogger(ElasticsearchChunkIndex.class);

	private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

	private final ObjectMapper mapper = new ObjectMapper();

	private final String baseUrl;

	private final String index;

	private final String authorization;

	private final String model;

	private final String version;

	private final int dimensions;

	public ElasticsearchChunkIndex(@Value("${elasticsearch.url}") String baseUrl,
			@Value("${elasticsearch.username}") String username, @Value("${elasticsearch.password}") String password,
			@Value("${elasticsearch.index:know_chunks}") String index,
			@Value("${jina.model:jina-embeddings-v5-omni-small}") String model,
			@Value("${jina.dimensions:1024}") int dimensions,
			@Value("${jina.embedding-version:v1}") String version) {
		this.baseUrl = baseUrl;
		this.index = index;
		this.authorization = "Basic "
				+ Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
		this.model = model;
		this.dimensions = dimensions;
		this.version = version;
	}

	@Override
	public void ensureIndex() {
		HttpResponse<String> probe = send(request(indexPath()).GET().build());
		if (probe.statusCode() == 200) {
			return;
		}
		if (probe.statusCode() != 404) {
			throw new IllegalStateException("index probe failed: " + probe.statusCode());
		}
		HttpResponse<String> created = send(request(indexPath()).header("Content-Type", "application/json")
			.PUT(HttpRequest.BodyPublishers.ofString(mappingJson(), StandardCharsets.UTF_8))
			.build());
		if (created.statusCode() / 100 != 2 && created.statusCode() != 400) {
			throw new IllegalStateException("index creation failed: " + created.statusCode());
		}
		log.info("向量索引已创建: index={}", index);
	}

	@Override
	public void deleteByDocument(long documentId) {
		ObjectNode body = mapper.createObjectNode();
		body.putObject("query").putObject("term").put("document_id", documentId);
		HttpResponse<String> response;
		try {
			response = send(request("/" + index + "/_delete_by_query")
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8))
				.build());
		}
		catch (JsonProcessingException ex) {
			throw new IllegalStateException("cannot build delete request", ex);
		}
		if (response.statusCode() == 404) {
			return;
		}
		if (response.statusCode() / 100 != 2) {
			throw new IllegalStateException("delete by document failed: " + response.statusCode());
		}
	}

	@Override
	public void index(List<ChunkVector> vectors) {
		if (vectors.isEmpty()) {
			return;
		}
		StringBuilder payload = new StringBuilder();
		try {
			for (ChunkVector vector : vectors) {
				ObjectNode action = mapper.createObjectNode();
				action.putObject("index").put("_id", String.valueOf(vector.chunk().getId()));
				payload.append(mapper.writeValueAsString(action)).append('\n');
				payload.append(mapper.writeValueAsString(documentOf(vector))).append('\n');
			}
		}
		catch (JsonProcessingException ex) {
			throw new IllegalStateException("cannot build bulk request", ex);
		}
		HttpResponse<String> response = send(request("/" + index + "/_bulk")
			.header("Content-Type", "application/x-ndjson")
			.POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
			.build());
		if (response.statusCode() / 100 != 2) {
			throw new IllegalStateException("bulk index failed: " + response.statusCode());
		}
		JsonNode root;
		try {
			root = mapper.readTree(response.body());
		}
		catch (JsonProcessingException ex) {
			throw new IllegalStateException("cannot parse bulk response", ex);
		}
		if (root.path("errors").asBoolean(false)) {
			throw new IllegalStateException("bulk index reported errors");
		}
	}

	private ObjectNode documentOf(ChunkVector vector) {
		DocumentChunk chunk = vector.chunk();
		ObjectNode document = mapper.createObjectNode();
		document.put("chunk_id", chunk.getId());
		document.put("document_id", chunk.getDocumentId());
		if (chunk.getParentId() != null) {
			document.put("parent_id", chunk.getParentId());
		}
		document.put("chunk_type", chunk.getChunkType());
		document.put("section_path", chunk.getSectionPath());
		document.put("ordinal", chunk.getOrdinal());
		document.put("char_count", chunk.getCharCount());
		document.put("content", chunk.getContent());
		document.put("embedding_model", model);
		document.put("embedding_version", version);
		ArrayNode embedding = document.putArray("embedding");
		for (float value : vector.embedding()) {
			embedding.add(value);
		}
		return document;
	}

	private String mappingJson() {
		return """
				{"mappings":{"properties":{
				  "chunk_id":{"type":"long"},
				  "document_id":{"type":"long"},
				  "parent_id":{"type":"long"},
				  "chunk_type":{"type":"keyword"},
				  "section_path":{"type":"keyword"},
				  "ordinal":{"type":"integer"},
				  "char_count":{"type":"integer"},
				  "content":{"type":"text","analyzer":"ik_max_word","search_analyzer":"ik_smart"},
				  "embedding":{"type":"dense_vector","dims":%d,"index":true,"similarity":"cosine"},
				  "embedding_model":{"type":"keyword"},
				  "embedding_version":{"type":"keyword"}
				}}}""".formatted(dimensions);
	}

	private String indexPath() {
		return "/" + index;
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create(baseUrl + path))
			.timeout(Duration.ofSeconds(30))
			.header("Accept", "application/json")
			.header("Authorization", authorization);
	}

	private HttpResponse<String> send(HttpRequest request) {
		try {
			return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		}
		catch (IOException ex) {
			throw new IllegalStateException("elasticsearch request failed", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("elasticsearch request interrupted", ex);
		}
	}
}
