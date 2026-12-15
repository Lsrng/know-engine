package cn.gzhu.know.excel;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcelSummaryMarkdownTest {

	private final ExcelSummaryMarkdown markdown = new ExcelSummaryMarkdown();

	@Test
	void rendersReadySheetWithColumnTableAndFirstFiveRows() {
		List<ColumnMeta> columns = List.of(
				new ColumnMeta("c1", 0, "地区", InferredType.TEXT, null, null, true, List.of("华东")),
				new ColumnMeta("c2", 1, "达成率", InferredType.NUMBER, null, "0.00%", true, List.of("12.50%")),
				new ColumnMeta("c3", 2, "金额|含税", InferredType.NUMBER, "万元", null, false, List.of()));
		List<List<String>> samples = List.of(
				Arrays.asList("华东", "12.50%", "1,234.00"),
				Arrays.asList("华南", "50.00%", "2,000.00"),
				Arrays.asList("华北", "25.00%", "3,000.00"),
				Arrays.asList("西南", "40.00%", "4,000.00"),
				Arrays.asList("东北", "60.00%", "5,000.00"),
				Arrays.asList("海外", "80.00%", "6,000.00"));
		SheetRecord sheet = new SheetRecord(0, "销售", "x1s0", SheetStatus.READY, 6, 3, 1, "表头行 1", columns,
				samples);

		String rendered = markdown.render(new ExcelIngestionResult(1, List.of(sheet)));

		assertTrue(rendered.startsWith("## 工作表：销售\n\n"));
		assertTrue(rendered.contains("物理表名：`x1s0`"));
		assertTrue(rendered.contains("| c1 | 地区 | TEXT |  |  |"));
		assertTrue(rendered.contains("| c2 | 达成率 | NUMBER |  | 0.00% |"));
		assertTrue(rendered.contains("| c3 | 金额\\|含税 | NUMBER | 万元 | 不可用 |"));
		assertTrue(rendered.contains("前 5 行样例："));
		assertTrue(rendered.contains("| 华东 | 12.50% | 1,234.00 |"));
		assertTrue(rendered.contains("| 东北 | 60.00% | 5,000.00 |"));
		assertFalse(rendered.contains("海外"));
	}

	@Test
	void rendersFailedSheetAsSingleReasonLine() {
		SheetRecord failed = new SheetRecord(1, "说明", null, SheetStatus.FAILED, 0, 1, null,
				"HEADER_NOT_FOUND: 前 10 行没有非空单元格 ≥ 2 的行", List.of(), List.of());

		String rendered = markdown.render(new ExcelIngestionResult(1, List.of(failed)));

		assertTrue(rendered.equals("## 工作表：说明\n\n该工作表未能结构化：HEADER_NOT_FOUND"));
	}

	@Test
	void escapesPipesAndNewlinesInsideSamples() {
		SheetRecord sheet = new SheetRecord(0, "明细", "x1s0", SheetStatus.READY, 1, 1, 1, "表头行 1",
				List.of(new ColumnMeta("c1", 0, "备注", InferredType.TEXT, null, null, true, List.of())),
				List.of(List.of("第一行\n第二行|x")));

		String rendered = markdown.render(new ExcelIngestionResult(1, List.of(sheet)));

		assertTrue(rendered.contains("| 第一行 第二行\\|x |"));
	}

}
