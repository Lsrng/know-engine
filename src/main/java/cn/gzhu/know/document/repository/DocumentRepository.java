package cn.gzhu.know.document.repository;

import java.util.List;
import java.util.Optional;

import cn.gzhu.know.document.entity.Document;

public interface DocumentRepository {

	void save(Document document);

	Optional<Document> findById(long id);

	void update(Document document);

	void deleteById(long id);

	void deleteByObjectKey(String objectKey);

	List<Document> findActive(long offset, int size);

	long countActive();

	boolean markDeleted(long id);

	boolean markConverted(long id, String convertedObjectKey);

	boolean markChunked(long id);

	boolean markVectorStored(long id);
}
