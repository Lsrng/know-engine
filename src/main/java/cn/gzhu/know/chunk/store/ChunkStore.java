package cn.gzhu.know.chunk.store;

import java.util.List;

import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.model.DocumentChunk;

public interface ChunkStore {

	boolean replaceAndMarkChunked(long documentId, List<ChunkDraft> drafts);

	List<DocumentChunk> findLeaves(long documentId);

	void deleteByDocument(long documentId);
}
