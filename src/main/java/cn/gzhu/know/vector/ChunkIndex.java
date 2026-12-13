package cn.gzhu.know.vector;

import java.util.List;

public interface ChunkIndex {

	void ensureIndex();

	void deleteByDocument(long documentId);

	void index(List<ChunkVector> vectors);
}
