package cn.gzhu.know.vector.embedding;

import java.util.List;

public interface EmbeddingClient {

	/**
	 * 按输入顺序返回等量向量，失败即抛出。
	 */
	List<float[]> embed(List<String> texts);
}
