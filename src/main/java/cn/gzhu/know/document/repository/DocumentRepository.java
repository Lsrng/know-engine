package cn.gzhu.know.document.repository;

import java.util.Optional;

import cn.gzhu.know.document.entity.Document;

public interface DocumentRepository {

	void save(Document document);

	Optional<Document> findById(long id);

	void update(Document document);

	void deleteById(long id);

	void deleteByObjectKey(String objectKey);
}
