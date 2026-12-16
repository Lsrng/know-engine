package cn.gzhu.know.chunk.store;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.model.ChunkLevel;
import cn.gzhu.know.chunk.model.DocumentChunk;
import cn.gzhu.know.document.entity.Document;
import cn.gzhu.know.document.entity.DocumentStatus;
import cn.gzhu.know.document.mapper.DocumentMapper;


import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class MyBatisChunkStore implements ChunkStore {

	private final DocumentChunkMapper chunkMapper;
	private final DocumentMapper documentMapper;

	public MyBatisChunkStore(DocumentChunkMapper chunkMapper, DocumentMapper documentMapper) {
		this.chunkMapper = chunkMapper;
		this.documentMapper = documentMapper;
	}

	@Override
	@Transactional
	public boolean replaceAndMarkChunked(long documentId, List<ChunkDraft> drafts) {
		// 状态推进必须最先执行：文档已删除或状态不符时直接中止，不删除旧分块也不写入新分块。
		int updated = documentMapper.update(null, Wrappers.<Document>lambdaUpdate()
			.set(Document::getStatus, DocumentStatus.CHUNKED.name())
			.set(Document::getUpdatedAt, LocalDateTime.now())
			.eq(Document::getId, documentId)
			.isNull(Document::getDeletedAt)
			.eq(Document::getStatus, DocumentStatus.CONVERTED.name()));
		if (updated == 0) {
			return false;
		}

		chunkMapper.delete(Wrappers.<DocumentChunk>lambdaQuery().eq(DocumentChunk::getDocumentId, documentId));

		Map<Integer, Long> ids = new HashMap<>();
		LocalDateTime now = LocalDateTime.now();
		for (int index = 0; index < drafts.size(); index++) {
			ChunkDraft draft = drafts.get(index);
			DocumentChunk chunk = new DocumentChunk();
			chunk.setDocumentId(documentId);
			chunk.setParentId(draft.parentIndex() == null ? null : ids.get(draft.parentIndex()));
			chunk.setChunkLevel(draft.level().name());
			chunk.setChunkType(draft.type().name());
			chunk.setOrdinal(index);
			chunk.setSectionPath(draft.sectionPath());
			chunk.setContent(draft.content());
			chunk.setCharCount(draft.content().codePointCount(0, draft.content().length()));
			chunk.setContentHash(sha256(draft.content()));
			chunk.setCreatedAt(now);
			chunkMapper.insert(chunk);
			ids.put(index, chunk.getId());
		}
		return true;
	}

	@Override
	public void deleteByDocument(long documentId) {
		chunkMapper.delete(Wrappers.<DocumentChunk>lambdaQuery().eq(DocumentChunk::getDocumentId, documentId));
	}

	@Override
	public List<DocumentChunk> findLeaves(long documentId) {
		return chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
			.eq(DocumentChunk::getDocumentId, documentId)
			.eq(DocumentChunk::getChunkLevel, ChunkLevel.LEAF.name())
			.orderByAsc(DocumentChunk::getOrdinal));
	}

	private String sha256(String content) {		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hash = digest.digest(content.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 unavailable", ex);
		}
	}
}
