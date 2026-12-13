package cn.gzhu.know.chunk;

import java.util.List;

public interface ChunkStore {

	void replaceAndMarkChunked(long documentId, List<ChunkDraft> drafts);

	List<DocumentChunk> findLeaves(long documentId);
}
