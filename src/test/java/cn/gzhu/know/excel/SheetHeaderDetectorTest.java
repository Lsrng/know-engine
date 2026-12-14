package cn.gzhu.know.excel;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SheetHeaderDetectorTest {

	@Test
	void detectsHeaderAndInfersColumnMeta() {
		List<SampleRow> sample = List.of(
				row(1, text("地区"), text("销售额（万元）"), text("成交日期"), text("达成率")),
				row(2, text("华东"), number("100"), date("2024/1/5", "45296"), formatted("12.50%", "0.125")),
				row(3, text("华南"), number("200"), date("2024/1/6", "45297"), formatted("20.00%", "0.2")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertTrue(analysis.ready());
		assertEquals(1, analysis.headerRowNo());
		assertEquals(4, analysis.columnCount());
		assertEquals(4, analysis.columns().size());

		ColumnMeta region = analysis.columns().get(0);
		assertEquals("c1", region.columnKey());
		assertEquals("地区", region.originalName());
		assertEquals(InferredType.TEXT, region.inferredType());
		assertEquals(List.of("华东", "华南"), region.sampleValues());

		ColumnMeta amount = analysis.columns().get(1);
		assertEquals(InferredType.NUMBER, amount.inferredType());
		assertEquals("万元", amount.unit());
		assertTrue(amount.formatAvailable());

		assertEquals(InferredType.DATE, analysis.columns().get(2).inferredType());
		assertEquals("0.00%", analysis.columns().get(3).formatString());
		assertEquals("表头行 1，列 4，覆盖 100%", analysis.evidence());
	}

	@Test
	void findsHeaderBelowTitleRow() {
		List<SampleRow> sample = List.of(row(1, text("2024 年销售明细")), row(2, text("地区"), text("金额")),
				row(3, text("华东"), number("100")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertTrue(analysis.ready());
		assertEquals(2, analysis.headerRowNo());
	}

	@Test
	void rejectsSheetWithoutHeaderRow() {
		List<SampleRow> sample = List.of(row(1, text("标题")), row(2, text("副标题")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertFalse(analysis.ready());
		assertEquals(SheetFailureReason.HEADER_NOT_FOUND, analysis.failure());
	}

	@Test
	void rejectsHeaderRowThatIsAllNumbers() {
		List<SampleRow> sample = List.of(row(1, number("1"), number("2")), row(2, number("3"), number("4")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertFalse(analysis.ready());
		assertEquals(SheetFailureReason.HEADER_NOT_FOUND, analysis.failure());
	}

	@Test
	void rejectsHeaderThatDoesNotCoverDataColumns() {
		List<SampleRow> sample = List.of(row(1, text("地区"), text("金额")),
				row(2, text("华东"), number("100"), number("1"), number("2"), number("3")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertFalse(analysis.ready());
		assertEquals(SheetFailureReason.HEADER_NOT_FOUND, analysis.failure());
		assertTrue(analysis.evidence().contains("覆盖数据列 40%"));
	}

	@Test
	void rejectsColumnWithMixedTypes() {
		List<SampleRow> sample = List.of(row(1, text("地区"), text("数量")),
				row(2, text("华东"), number("100")), row(3, text("华南"), text("待定")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertFalse(analysis.ready());
		assertEquals(SheetFailureReason.COLUMN_TYPE_INCONSISTENT, analysis.failure());
		assertTrue(analysis.evidence().contains("c2"));
	}

	@Test
	void rejectsRateColumnWithoutFormat() {
		List<SampleRow> sample = List.of(row(1, text("地区"), text("达成率")),
				row(2, text("华东"), plain("0.125")), row(3, text("华南"), plain("0.5")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertFalse(analysis.ready());
		assertEquals(SheetFailureReason.FORMAT_UNKNOWN, analysis.failure());
		assertTrue(analysis.evidence().contains("达成率"));
	}

	@Test
	void rejectsDateSerialColumnWithoutFormat() {
		List<SampleRow> sample = List.of(row(1, text("地区"), text("日期")),
				row(2, text("华东"), plain("45296")), row(3, text("华南"), plain("45297")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertFalse(analysis.ready());
		assertEquals(SheetFailureReason.FORMAT_UNKNOWN, analysis.failure());
		assertTrue(analysis.evidence().contains("日期序列号"));
	}

	@Test
	void keepsPlainNumberColumnWithoutFormatWhenUnitIsClear() {
		List<SampleRow> sample = List.of(row(1, text("地区"), text("数量")),
				row(2, text("华东"), plain("100")), row(3, text("华南"), plain("200")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertTrue(analysis.ready());
		assertFalse(analysis.columns().get(1).formatAvailable());
		assertNull(analysis.columns().get(1).formatString());
	}

	@Test
	void rejectsEmptySample() {
		SheetAnalysis analysis = SheetHeaderDetector.detect(List.of(), 40);

		assertFalse(analysis.ready());
		assertEquals(SheetFailureReason.EMPTY_SHEET, analysis.failure());
		assertEquals(0, analysis.columnCount());
	}

	@Test
	void rejectsHeaderOnlySheet() {
		SheetAnalysis analysis = SheetHeaderDetector.detect(List.of(row(1, text("地区"), text("数量"))), 40);

		assertFalse(analysis.ready());
		assertEquals(SheetFailureReason.EMPTY_SHEET, analysis.failure());
	}

	@Test
	void rejectsTooManyColumns() {
		List<SampleRow> sample = List.of(row(1, text("a"), text("b"), text("c")),
				row(2, text("1"), text("2"), text("3")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 2);

		assertFalse(analysis.ready());
		assertEquals(SheetFailureReason.TOO_MANY_COLUMNS, analysis.failure());
		assertEquals(3, analysis.columnCount());
	}

	@Test
	void suffixesDuplicateHeaderNames() {
		List<SampleRow> sample = List.of(row(1, text("金额"), text("金额"), text("金额")),
				row(2, number("1"), number("2"), number("3")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertTrue(analysis.ready());
		assertEquals(List.of("金额", "金额_2", "金额_3"),
				analysis.columns().stream().map(ColumnMeta::originalName).toList());
	}

	@Test
	void keepsColumnWithEmptyHeader() {
		List<SampleRow> sample = List.of(row(1, text("名称"), null, text("数量"), text("单价"), text("金额")),
				row(2, text("螺丝"), text("备注"), number("1"), number("2"), number("3")));

		SheetAnalysis analysis = SheetHeaderDetector.detect(sample, 40);

		assertTrue(analysis.ready());
		assertEquals(5, analysis.columns().size());
		assertNull(analysis.columns().get(1).originalName());
		assertEquals("c2", analysis.columns().get(1).columnKey());
	}

	private static SampleRow row(int rowNo, SheetCell... cells) {
		Map<Integer, SheetCell> map = new LinkedHashMap<>();
		for (int index = 0; index < cells.length; index++) {
			if (cells[index] != null) {
				map.put(index, cells[index]);
			}
		}
		return new SampleRow(rowNo, map);
	}

	private static SheetCell text(String value) {
		return new SheetCell(CellKind.TEXT, value, null, null, true);
	}

	private static SheetCell number(String value) {
		return new SheetCell(CellKind.NUMBER, value, new BigDecimal(value), "General", true);
	}

	private static SheetCell formatted(String display, String value) {
		return new SheetCell(CellKind.NUMBER, display, new BigDecimal(value), "0.00%", true);
	}

	private static SheetCell plain(String value) {
		return new SheetCell(CellKind.NUMBER, value, new BigDecimal(value), null, false);
	}

	private static SheetCell date(String display, String serial) {
		return new SheetCell(CellKind.DATE, display, new BigDecimal(serial), "yyyy/m/d", true);
	}

}
