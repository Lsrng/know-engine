package cn.gzhu.know.vector.service;

import java.util.ArrayList;
import java.util.List;

import cn.gzhu.know.chunk.store.ChunkStore;
import cn.gzhu.know.chunk.model.DocumentChunk;
import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.entity.DocumentStatus;
import cn.gzhu.know.document.repository.DocumentRepository;
import cn.gzhu.know.vector.embedding.EmbeddingClient;
import cn.gzhu.know.vector.embedding.EmbeddingText;
import cn.gzhu.know.vector.index.ChunkIndex;
import cn.gzhu.know.vector.model.ChunkVector;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class VectorStorageService {

	private static final Logger log = LoggerFactory.getLogger(VectorStorageService.class);

	private static final int EMBED_BATCH = 10;

	private static final int INDEX_BATCH = 500;

	private final DocumentRepository repository;

	private final ChunkStore chunkStore;

	private final EmbeddingClient embeddingClient;

	private final ChunkIndex chunkIndex;

	public VectorStorageService(DocumentRepository repository, ChunkStore chunkStore, EmbeddingClient embeddingClient,
			ChunkIndex chunkIndex) {
		this.repository = repository;
		this.chunkStore = chunkStore;
		this.embeddingClient = embeddingClient;
		this.chunkIndex = chunkIndex;
	}

	public void store(long documentId) {
		Document document = repository.findById(documentId).orElse(null);
		if (document == null) {
			log.warn("向量存储找不到元数据: documentId={}", documentId);
			return;
		}
		if (document.getDeletedAt() != null) {
			log.info("向量存储跳过: documentId={}, reason=deleted", documentId);
			return;
		}
		if (!DocumentStatus.CHUNKED.name().equals(document.getStatus())) {
			log.info("向量存储跳过: documentId={}, status={}", documentId, document.getStatus());
			return;
		}
		int batch = 0;
		try {
			List<DocumentChunk> leaves = chunkStore.findLeaves(documentId);
			List<ChunkVector> vectors = new ArrayList<>(leaves.size());
			int skipped = 0;
			for (int from = 0; from < leaves.size(); from += EMBED_BATCH) {
				batch++;
				List<DocumentChunk> candidates = new ArrayList<>();
				List<String> texts = new ArrayList<>();
				for (DocumentChunk leaf : leaves.subList(from, Math.min(from + EMBED_BATCH, leaves.size()))) {
					String text = EmbeddingText.of(leaf);
					if (text.isEmpty()) {
						skipped++;
						continue;
					}
					candidates.add(leaf);
					texts.add(text);
				}
				if (texts.isEmpty()) {
					continue;
				}
				List<float[]> embeddings = embeddingClient.embed(texts);
				for (int i = 0; i < candidates.size(); i++) {
					vectors.add(new ChunkVector(candidates.get(i), embeddings.get(i)));
				}
			}

			chunkIndex.deleteByDocument(documentId);
			for (int from = 0; from < vectors.size(); from += INDEX_BATCH) {
				chunkIndex.index(vectors.subList(from, Math.min(from + INDEX_BATCH, vectors.size())));
			}

			if (!repository.markVectorStored(documentId)) {
				log.info("向量存储未推进状态: documentId={}, reason=document-deleted-or-status-mismatch", documentId);
				try {
					chunkIndex.deleteByDocument(documentId);
				}
				catch (RuntimeException cleanupEx) {
					log.error("向量存储清理失败: documentId={}, step=vector-index-cleanup, error={}", documentId,
							cleanupEx.getClass().getSimpleName());
				}
				return;
			}
			log.info("文档向量存储完成: documentId={}, chunks={}, skipped={}", documentId, vectors.size(), skipped);
		}
		catch (Exception ex) {
			log.error("文档向量存储失败: documentId={}, batch={}, reason={}", documentId, batch,
					ex.getClass().getSimpleName());
		}
	}
}
