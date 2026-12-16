package cn.gzhu.know.vector.embedding;

import cn.gzhu.know.chunk.model.DocumentChunk;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddingTextTest {

	@Test
	void putsSectionPathInFrontOfBody() {
		DocumentChunk chunk = chunk("第3章 > 3.2 安装", "把管理端装在独立机器上。");

		assertEquals("第3章 > 3.2 安装\n把管理端装在独立机器上。", EmbeddingText.of(chunk));
	}

	@Test
	void stripsImageReferencesAndHtmlTags() {
		DocumentChunk chunk = chunk("示意图",
				"如图所示。\n\n![结构](images/abc.png)\n\n<p align=\"center\">图 1</p>\n\n结束。");

		String text = EmbeddingText.of(chunk);

		assertFalse(text.contains("images/abc.png"));
		assertFalse(text.contains("<p"));
		assertTrue(text.contains("如图所示。"));
		assertTrue(text.contains("图 1"));
	}

	@Test
	void collapsesBlankLines() {
		assertEquals("甲\n\n乙", EmbeddingText.clean("甲\n\n\n\n\n乙"));
	}

	@Test
	void chunkWithOnlyAnImageProducesEmptyText() {
		DocumentChunk chunk = chunk("示意图", "![结构](images/abc.png)");

		assertEquals("", EmbeddingText.of(chunk));
	}

	private DocumentChunk chunk(String sectionPath, String content) {
		DocumentChunk chunk = new DocumentChunk();
		chunk.setSectionPath(sectionPath);
		chunk.setContent(content);
		chunk.setChunkLevel("LEAF");
		return chunk;
	}
}
