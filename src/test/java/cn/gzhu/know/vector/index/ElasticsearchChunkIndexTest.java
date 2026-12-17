package cn.gzhu.know.vector.index;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import cn.gzhu.know.chunk.model.DocumentChunk;
import cn.gzhu.know.vector.model.ChunkVector;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ElasticsearchChunkIndexTest {

	@Test
	void bulkRequestTargetsConfiguredIndex() throws IOException {
		AtomicReference<String> capturedPath = new AtomicReference<>();
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			capturedPath.set(exchange.getRequestURI().getPath());
			byte[] body = "{\"errors\":false}".getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		try {
			ElasticsearchChunkIndex index = new ElasticsearchChunkIndex(
					"http://127.0.0.1:" + server.getAddress().getPort(), "elastic", "secret", "know_chunks", "model", 4,
					"v1");
			DocumentChunk chunk = new DocumentChunk();
			chunk.setId(1L);
			chunk.setDocumentId(2L);

			index.index(List.of(new ChunkVector(chunk, new float[] { 1f, 0f, 0f, 0f })));

			assertEquals("/know_chunks/_bulk", capturedPath.get());
		}
		finally {
			server.stop(0);
		}
	}
}
