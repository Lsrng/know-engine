package cn.gzhu.know.chunk.splitter;

import java.util.List;

import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.model.ChunkLevel;
import cn.gzhu.know.chunk.model.ChunkType;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownChunkSplitterTest {

	private final ChunkSplitter splitter = new MarkdownChunkSplitter();

	@Test
	void splitsShortSectionsByHeadingAndKeepsPath() {
		String markdown = """
				# 第一章 概览
				本章介绍系统。

				## 1.1 目标
				目标是可用。
				""";

		List<ChunkDraft> drafts = splitter.split(markdown);

		assertEquals(2, drafts.size());
		assertEquals(ChunkLevel.LEAF, drafts.get(0).level());
		assertNull(drafts.get(0).parentIndex());
		assertEquals("第一章 概览", drafts.get(0).sectionPath());
		assertEquals("本章介绍系统。", drafts.get(0).content());
		assertEquals(ChunkLevel.LEAF, drafts.get(1).level());
		assertEquals("第一章 概览 > 1.1 目标", drafts.get(1).sectionPath());
		assertEquals("目标是可用。", drafts.get(1).content());
	}

	@Test
	void keepsPreambleBeforeFirstHeading() {
		List<ChunkDraft> drafts = splitter.split("开头说明。\n\n# 第一章\n正文。");

		assertEquals(2, drafts.size());
		assertEquals("(前言)", drafts.get(0).sectionPath());
		assertEquals("开头说明。", drafts.get(0).content());
		assertEquals("第一章", drafts.get(1).sectionPath());
	}

	@Test
	void headingWithoutBodyProducesNoChunk() {
		assertEquals(0, splitter.split("# 只有标题\n").size());
		assertEquals(0, splitter.split("").size());
		assertEquals(0, splitter.split("\n\n\n").size());
	}

	@Test
	void oversizedSectionKeepsWholeTextInParentAndSplitsLeavesWithOverlap() {
		StringBuilder markdown = new StringBuilder("# 第一章 安装\n");
		StringBuilder body = new StringBuilder();
		String sentence = "这是一个用于测试分块的句子。";
		for (int i = 1; i <= 25; i++) {
			String paragraph = "第" + i + "段：" + sentence.repeat(4);
			markdown.append(paragraph).append("\n\n");
			if (i > 1) {
				body.append("\n\n");
			}
			body.append(paragraph);
		}

		List<ChunkDraft> drafts = splitter.split(markdown.toString());

		assertEquals(ChunkLevel.SECTION, drafts.get(0).level());
		assertNull(drafts.get(0).parentIndex());
		assertEquals("第一章 安装", drafts.get(0).sectionPath());
		assertEquals(body.toString(), drafts.get(0).content());

		List<ChunkDraft> leaves = drafts.subList(1, drafts.size());
		assertTrue(leaves.size() >= 2, "超长章节应切出至少两个叶子块");
		for (ChunkDraft leaf : leaves) {
			assertEquals(ChunkLevel.LEAF, leaf.level());
			assertEquals(0, leaf.parentIndex().intValue());
			assertEquals("第一章 安装", leaf.sectionPath());
			int length = leaf.content().codePointCount(0, leaf.content().length());
			assertTrue(length <= 1000, "叶子块不得超过硬上限");
			assertTrue(length >= 100, "碎片要并入相邻块");
		}

		String joined = String.join("\n\n", leaves.stream().map(ChunkDraft::content).toList());
		for (int i = 1; i <= 25; i++) {
			assertTrue(joined.contains("第" + i + "段："), "第 " + i + " 段不应丢失");
		}

		String first = leaves.get(0).content();
		String second = leaves.get(1).content();
		int overlap = Math.min(first.length(), second.length());
		while (overlap > 0 && !first.endsWith(second.substring(0, overlap))) {
			overlap--;
		}
		assertTrue(overlap >= 20, "下一块应以上一块的结尾开头");
		String before = first.substring(0, first.length() - overlap).stripTrailing();
		assertTrue(before.endsWith("。") || before.endsWith("."), "重叠应从一个完整句子开始");
	}

	@Test
	void shortTableStaysWhole() {
		String markdown = """
				# 参数
				| 参数 | 说明 |
				| --- | --- |
				| A | 固定值 |
				| B | 可变 |
				""";

		List<ChunkDraft> drafts = splitter.split(markdown);

		assertEquals(1, drafts.size());
		assertEquals(ChunkType.TABLE, drafts.get(0).type());
		assertTrue(drafts.get(0).content().startsWith("| 参数 | 说明 |"));
		assertTrue(drafts.get(0).content().contains("| B | 可变 |"));
	}

	@Test
	void oversizedTableRepeatsHeaderInEveryLeaf() {
		StringBuilder markdown = new StringBuilder("# 参数\n| 参数 | 说明 |\n| --- | --- |\n");
		for (int i = 1; i <= 100; i++) {
			markdown.append("| r").append(i).append(" | v").append(i).append(" |\n");
		}

		List<ChunkDraft> drafts = splitter.split(markdown.toString());

		assertEquals(ChunkLevel.SECTION, drafts.get(0).level());
		List<ChunkDraft> leaves = drafts.subList(1, drafts.size());
		assertTrue(leaves.size() >= 2);
		int rows = 0;
		for (ChunkDraft leaf : leaves) {
			assertEquals(ChunkType.TABLE, leaf.type());
			assertTrue(leaf.content().startsWith("| 参数 | 说明 |\n| --- | --- |"), "每段都要重复表头");
			for (String line : leaf.content().split("\n")) {
				if (line.startsWith("| r")) {
					rows++;
				}
			}
		}
		assertEquals(100, rows, "拆表不能丢行");
	}

	@Test
	void hashInsideFencedCodeIsNotAHeading() {
		String markdown = """
				# 标题一
				```java
				# 这不是标题
				int x = 1;
				```
				正文。
				""";

		List<ChunkDraft> drafts = splitter.split(markdown);

		assertEquals(1, drafts.size());
		assertEquals("标题一", drafts.get(0).sectionPath());
		assertEquals(ChunkType.TEXT, drafts.get(0).type());
		assertTrue(drafts.get(0).content().contains("# 这不是标题"));
		assertTrue(drafts.get(0).content().contains("int x = 1;"));
	}

	@Test
	void imageReferenceStaysInChunkContent() {
		String markdown = """
				# 示意图
				如图所示。

				![结构](images/abc.png)
				""";

		List<ChunkDraft> drafts = splitter.split(markdown);

		assertEquals(1, drafts.size());
		assertTrue(drafts.get(0).content().contains("![结构](images/abc.png)"));
	}

	@Test
	void countsCodePointsNotUtf16Units() {
		String markdown = "# 表情\n" + "😀".repeat(900);

		List<ChunkDraft> drafts = splitter.split(markdown);

		assertEquals(1, drafts.size());
		assertEquals(ChunkLevel.LEAF, drafts.get(0).level());
	}
}
