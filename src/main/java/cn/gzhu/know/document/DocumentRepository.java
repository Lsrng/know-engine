package cn.gzhu.know.document;

import java.util.Optional;

public interface DocumentRepository {

	long nextId();

	void releaseId(long id);

	void save(Document document);

	Optional<Document> findById(long id);

	void update(Document document);

	void deleteById(long id);
}
