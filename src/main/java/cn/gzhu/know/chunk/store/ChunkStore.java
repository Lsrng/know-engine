package cn.gzhu.know.chunk.store;

import java.util.List;

import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.model.DocumentChunk;

public interface ChunkStore {

	void replaceAndMarkChunked(long documentId, List<ChunkDraft> drafts);

	List<DocumentChunk> findLeaves(long documentId);
}
