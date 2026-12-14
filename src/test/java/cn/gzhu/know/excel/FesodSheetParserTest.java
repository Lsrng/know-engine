package cn.gzhu.know.excel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FesodSheetParserTest {

	private final FesodSheetParser parser = new FesodSheetParser();

	@Test
	void readsDisplayTextWithFormats() {
		byte[] xlsx = ExcelFixtures.xlsx(ExcelFixtures.sheet(0, "销售",
				ExcelFixtures.row(ExcelFixtures.text("地区"), ExcelFixtures.text("达成率"), ExcelFixtures.text("金额"),
						ExcelFixtures.text("日期"), ExcelFixtures.text("编号"), ExcelFixtures.text("合计")),
				ExcelFixtures.row(ExcelFixtures.text("华东"), ExcelFixtures.percent("0.125"),
						ExcelFixtures.thousands("1234"), ExcelFixtures.date(2024, 1, 5), ExcelFixtures.text("00123"),
						ExcelFixtures.formula("SUM(C2:C2)", "1234"))));

		List<SampleRow> sample = parser.sample(xlsx, 0);

		assertEquals(2, sample.size());
		assertEquals(1, sample.get(0).rowNo());
		assertEquals("地区", sample.get(0).cell(0).displayText());

		SampleRow data = sample.get(1);
		assertEquals(2, data.rowNo());
		assertEquals("12.50%", data.cell(1).displayText());
		assertEquals(CellKind.NUMBER, data.cell(1).kind());
		assertEquals("0.00%", data.cell(1).formatString());
		assertEquals("1,234.00", data.cell(2).displayText());
		assertEquals(CellKind.DATE, data.cell(3).kind());
		assertEquals("2024/1/5", data.cell(3).displayText());
		assertEquals(CellKind.TEXT, data.cell(4).kind());
		assertEquals("00123", data.cell(4).displayText());
		assertEquals("1234", data.cell(5).displayText());
	}

	@Test
	void skipsHiddenSheets() {
		byte[] xlsx = ExcelFixtures.xlsx(
				ExcelFixtures.hiddenSheet(0, "隐藏", ExcelFixtures.row(ExcelFixtures.text("a"), ExcelFixtures.text("b"))),
				ExcelFixtures.sheet(1, "可见", ExcelFixtures.row(ExcelFixtures.text("c"), ExcelFixtures.text("d"))));

		List<SheetRef> sheets = parser.sheets(xlsx);

		assertEquals(List.of(new SheetRef(1, "可见")), sheets);
	}

	@Test
	void readsVisibleSheetByPhysicalIndex() {
		byte[] xlsx = ExcelFixtures.xlsx(
				ExcelFixtures.hiddenSheet(0, "隐藏", ExcelFixtures.row(ExcelFixtures.text("a"), ExcelFixtures.text("b"))),
				ExcelFixtures.sheet(1, "可见",
						ExcelFixtures.row(ExcelFixtures.text("地区"), ExcelFixtures.text("金额")),
						ExcelFixtures.row(ExcelFixtures.text("华东"), ExcelFixtures.number("100"))));

		List<List<String>> rows = new ArrayList<>();
		parser.stream(xlsx, 1, 1, 2, (rowNo, values) -> rows.add(values));

		assertEquals(List.of(List.of("华东", "100")), rows);
	}

	@Test
	void streamsRowsBelowHeaderWithFixedWidth() {
		byte[] xlsx = ExcelFixtures.xlsx(ExcelFixtures.sheet(0, "销售",
				ExcelFixtures.row(ExcelFixtures.text("地区"), ExcelFixtures.text("数量"), ExcelFixtures.text("金额")),
				ExcelFixtures.row(ExcelFixtures.text("华东"), ExcelFixtures.number("1"), ExcelFixtures.number("2")),
				ExcelFixtures.row(ExcelFixtures.text("华南"), ExcelFixtures.number("3"))));

		List<Integer> rowNumbers = new ArrayList<>();
		List<List<String>> rows = new ArrayList<>();
		parser.stream(xlsx, 0, 1, 3, (rowNo, values) -> {
			rowNumbers.add(rowNo);
			rows.add(values);
		});

		assertEquals(List.of(2, 3), rowNumbers);
		assertEquals(List.of("华东", "1", "2"), rows.get(0));
		assertEquals(Arrays.asList("华南", "3", null), rows.get(1));
	}

	@Test
	void sampleIsLimitedToFirstHundredRows() {
		List<List<org.apache.fesod.sheet.metadata.data.WriteCellData<?>>> rows = new ArrayList<>();
		rows.add(ExcelFixtures.row(ExcelFixtures.text("地区"), ExcelFixtures.text("数量")));
		for (int index = 1; index <= 150; index++) {
			rows.add(ExcelFixtures.row(ExcelFixtures.text("行" + index), ExcelFixtures.number("1")));
		}
		byte[] xlsx = ExcelFixtures.xlsx(new ExcelFixtures.SheetSpec(0, "长表", false, rows));

		assertEquals(100, parser.sample(xlsx, 0).size());
	}

	@Test
	void readsLegacyXls() {
		byte[] xls = ExcelFixtures.xls(ExcelFixtures.sheet(0, "旧版",
				ExcelFixtures.row(ExcelFixtures.text("地区"), ExcelFixtures.text("金额")),
				ExcelFixtures.row(ExcelFixtures.text("华东"), ExcelFixtures.number("100"))));

		List<SampleRow> sample = parser.sample(xls, 0);

		assertEquals(2, sample.size());
		assertEquals("华东", sample.get(1).cell(0).displayText());
		assertEquals("100", sample.get(1).cell(1).displayText());
		assertFalse(sample.get(1).cell(1).displayText().contains("E+"));
	}

}
