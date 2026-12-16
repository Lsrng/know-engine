package cn.gzhu.know.vector.async;

public interface VectorStorageTaskDispatcher {

	void dispatch(long documentId);
}
