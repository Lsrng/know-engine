package cn.gzhu.know.document;

import java.util.Optional;

import org.springframework.stereotype.Repository;

@Repository
public class MyBatisPlusDocumentRepository implements DocumentRepository {

	private final DocumentMapper documentMapper;
	private final DocumentIdSequenceMapper sequenceMapper;

	public MyBatisPlusDocumentRepository(DocumentMapper documentMapper, DocumentIdSequenceMapper sequenceMapper) {
		this.documentMapper = documentMapper;
		this.sequenceMapper = sequenceMapper;
	}

	@Override
	public long nextId() {
		DocumentIdSequence sequence = new DocumentIdSequence();
		sequenceMapper.insert(sequence);
		return sequence.getId();
	}

	@Override
	public void releaseId(long id) {
		sequenceMapper.deleteById(id);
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
}
