package cn.gzhu.know.document.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.entity.DocumentStatus;
import cn.gzhu.know.document.mapper.DocumentMapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisPlusDocumentRepository implements DocumentRepository {

	private final DocumentMapper documentMapper;

	public MyBatisPlusDocumentRepository(DocumentMapper documentMapper) {
		this.documentMapper = documentMapper;
	}

	@Override
	public void save(Document document) {
		documentMapper.insert(document);
	}

	@Override
	public Optional<Document> findById(long id) {
		return Optional.ofNullable(documentMapper.selectById(id));
	}

	@Override
	public void update(Document document) {
		documentMapper.updateById(document);
	}

	@Override
	public void deleteById(long id) {
		documentMapper.deleteById(id);
	}

	@Override
	public void deleteByObjectKey(String objectKey) {
		documentMapper.delete(new LambdaQueryWrapper<Document>().eq(Document::getObjectKey, objectKey));
	}

	@Override
	public List<Document> findActive(long offset, int size) {
		LambdaQueryWrapper<Document> query = new LambdaQueryWrapper<Document>()
			.isNull(Document::getDeletedAt)
			.orderByDesc(Document::getId)
			.last("LIMIT " + size + " OFFSET " + offset);
		return documentMapper.selectList(query);
	}

	@Override
	public long countActive() {
		Long count = documentMapper.selectCount(new LambdaQueryWrapper<Document>()
			.isNull(Document::getDeletedAt));
		return count == null ? 0 : count;
	}

	@Override
	public boolean markDeleted(long id) {
		int updated = documentMapper.update(null, Wrappers.<Document>lambdaUpdate()
			.set(Document::getDeletedAt, LocalDateTime.now())
			.eq(Document::getId, id)
			.isNull(Document::getDeletedAt));
		return updated > 0;
	}

	@Override
	public boolean markConverted(long id, String convertedObjectKey) {
		int updated = documentMapper.update(null, Wrappers.<Document>lambdaUpdate()
			.set(Document::getConvertedObjectKey, convertedObjectKey)
			.set(Document::getStatus, DocumentStatus.CONVERTED.name())
			.set(Document::getUpdatedAt, LocalDateTime.now())
			.eq(Document::getId, id)
			.isNull(Document::getDeletedAt)
			.eq(Document::getStatus, DocumentStatus.UPLOADED.name()));
		return updated > 0;
	}

	@Override
	public boolean markChunked(long id) {
		int updated = documentMapper.update(null, Wrappers.<Document>lambdaUpdate()
			.set(Document::getStatus, DocumentStatus.CHUNKED.name())
			.set(Document::getUpdatedAt, LocalDateTime.now())
			.eq(Document::getId, id)
			.isNull(Document::getDeletedAt)
			.eq(Document::getStatus, DocumentStatus.CONVERTED.name()));
		return updated > 0;
	}

	@Override
	public boolean markVectorStored(long id) {
		int updated = documentMapper.update(null, Wrappers.<Document>lambdaUpdate()
			.set(Document::getStatus, DocumentStatus.VECTOR_STORED.name())
			.set(Document::getUpdatedAt, LocalDateTime.now())
			.eq(Document::getId, id)
			.isNull(Document::getDeletedAt)
			.eq(Document::getStatus, DocumentStatus.CHUNKED.name()));
		return updated > 0;
	}
}
