package cn.gzhu.know.vector.index;

import java.util.List;

import cn.gzhu.know.vector.model.ChunkVector;

public interface ChunkIndex {

	void ensureIndex();

	void deleteByDocument(long documentId);

	void index(List<ChunkVector> vectors);
}
