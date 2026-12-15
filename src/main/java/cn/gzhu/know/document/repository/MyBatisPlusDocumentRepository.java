package cn.gzhu.know.document.repository;

import java.util.Optional;

import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.mapper.DocumentMapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
}
