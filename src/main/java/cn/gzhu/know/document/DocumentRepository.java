package cn.gzhu.know.document;

public interface DocumentRepository {

	long nextId();

	void releaseId(long id);

	void save(Document document);

	void deleteById(long id);
}
