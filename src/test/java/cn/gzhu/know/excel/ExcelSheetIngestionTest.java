package cn.gzhu.know.excel;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 解析器与编排的真实拼接：样本由 Fesod 现场写，落表走 fake 网关，不碰 MySQL。
 */
class ExcelSheetIngestionTest {

	private final RecordingGateway gateway = new RecordingGateway();

	private final RecordingStore store = new RecordingStore();

	private final ExcelSheetIngestor ingestor = new ExcelSheetIngestor(new FesodSheetParser(), gateway, store, 50000,
			40);

	@Test
	void structuresRegularSheetAndRejectsDirtyOne() {
		byte[] xlsx = ExcelFixtures.xlsx(
				ExcelFixtures.sheet(0, "销售",
						ExcelFixtures.row(ExcelFixtures.text("地区"), ExcelFixtures.text("达成率"),
								ExcelFixtures.text("金额")),
						ExcelFixtures.row(ExcelFixtures.text("华东"), ExcelFixtures.percent("0.125"),
								ExcelFixtures.thousands("1234")),
						ExcelFixtures.row(ExcelFixtures.text("华南"), ExcelFixtures.percent("0.5"),
								ExcelFixtures.thousands("2000"))),
				ExcelFixtures.sheet(1, "说明", ExcelFixtures.row(ExcelFixtures.text("本表由销售部维护"))));

		ExcelIngestionResult result = ingestor.ingest(9, xlsx);

		assertEquals(2, result.sheets().size());
		SheetRecord sales = result.sheets().get(0);
		assertEquals(SheetStatus.READY, sales.status());
		assertEquals("x9s0", sales.tableName());
		assertEquals(1, sales.headerRowNo());
		assertEquals(3, sales.columnCount());
		assertEquals(2, sales.rowCount());
		assertEquals(List.of("地区", "达成率", "金额"),
				sales.columns().stream().map(ColumnMeta::originalName).toList());
		assertEquals("0.00%", sales.columns().get(1).formatString());
		assertTrue(sales.columns().stream().allMatch(ColumnMeta::formatAvailable));

		assertEquals(2, gateway.inserted.size());
		assertEquals(List.of(2, "华东", "12.50%", "1,234.00"), List.of(gateway.inserted.get(0)));
		assertEquals(List.of(3, "华南", "50.00%", "2,000.00"), List.of(gateway.inserted.get(1)));

		SheetRecord note = result.sheets().get(1);
		assertEquals(SheetStatus.FAILED, note.status());
		assertNull(note.tableName());
		assertTrue(note.evidence().startsWith(SheetFailureReason.HEADER_NOT_FOUND.name()));
		assertEquals(List.of("drop:x9s0", "create:x9s0:3", "insert:x9s0:2", "drop:x9s1"), gateway.calls);
	}

	@Test
	void rerunReplacesTableAndMetadataWithoutDuplicates() {
		byte[] xlsx = ExcelFixtures.xlsx(ExcelFixtures.sheet(0, "销售",
				ExcelFixtures.row(ExcelFixtures.text("地区"), ExcelFixtures.text("金额")),
				ExcelFixtures.row(ExcelFixtures.text("华东"), ExcelFixtures.number("100"))));

		ingestor.ingest(9, xlsx);
		ingestor.ingest(9, xlsx);

		assertEquals(List.of("drop:x9s0", "create:x9s0:2", "insert:x9s0:1", "drop:x9s0", "create:x9s0:2",
				"insert:x9s0:1"), gateway.calls);
		assertEquals(2, store.calls);
		assertEquals(1, store.sheets.size());
		assertEquals(1, gateway.inserted.size() / 2);
	}

	private static final class RecordingGateway implements SheetTableGateway {

		private final List<String> calls = new ArrayList<>();

		private final List<Object[]> inserted = new ArrayList<>();

		@Override
		public void drop(String tableName) {
			calls.add("drop:" + tableName);
		}

		@Override
		public void create(String tableName, int columnCount) {
			calls.add("create:" + tableName + ":" + columnCount);
		}

		@Override
		public void insert(String tableName, int columnCount, List<Object[]> rows) {
			calls.add("insert:" + tableName + ":" + rows.size());
			inserted.addAll(rows);
		}

	}

	private static final class RecordingStore implements ExcelSheetStore {

		private List<SheetRecord> sheets = List.of();

		private int calls;

		@Override
		public List<String> tableNames(long documentId) {
			return sheets.stream().map(SheetRecord::tableName).filter(Objects::nonNull).toList();
		}

		@Override
		public void replaceAll(long documentId, List<SheetRecord> sheets) {
			this.sheets = List.copyOf(sheets);
			this.calls++;
		}

		@Override
		public void deleteByDocument(long documentId) {
			this.sheets = List.of();
		}

	}

}
