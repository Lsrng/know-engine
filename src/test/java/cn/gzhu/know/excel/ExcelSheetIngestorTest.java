package cn.gzhu.know.excel;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcelSheetIngestorTest {

	private static final int MAX_ROWS = 50000;

	private static final int MAX_COLUMNS = 40;

	private final FakeParser parser = new FakeParser();

	private final FakeGateway gateway = new FakeGateway();

	private final FakeStore store = new FakeStore();

	private final ExcelSheetIngestor ingestor = new ExcelSheetIngestor(parser, gateway, store, MAX_ROWS, MAX_COLUMNS);

	@Test
	void createsTableAndPersistsMetadataForRegularSheet() {
		parser.sheet(0, "销售", regularSample(), List.of(List.of("华东", "100"), List.of("华南", "200")));

		ExcelIngestionResult result = ingestor.ingest(7, new byte[0]);

		assertEquals(List.of("drop:x7s0", "create:x7s0:2", "insert:x7s0:2"), gateway.calls);
		SheetRecord record = store.sheets.get(0);
		assertEquals(7, store.documentId);
		assertEquals(SheetStatus.READY, record.status());
		assertEquals("x7s0", record.tableName());
		assertEquals(2, record.rowCount());
		assertEquals(2, record.columnCount());
		assertEquals(1, record.headerRowNo());
		assertEquals(2, record.columns().size());
		assertEquals("表头行 1，列 2，覆盖 100%", record.evidence());
		assertTrue(result.anyReady());
		assertEquals(0, result.failedCount());
	}

	@Test
	void rejectsDirtySheetWithoutAffectingOthers() {
		parser.sheet(0, "标题页", List.of(row(1, text("标题")), row(2, text("副标题"))), List.of());
		parser.sheet(1, "销售", regularSample(), List.of(List.of("华东", "100")));

		ExcelIngestionResult result = ingestor.ingest(7, new byte[0]);

		SheetRecord dirty = store.sheets.get(0);
		assertEquals(SheetStatus.FAILED, dirty.status());
		assertNull(dirty.tableName());
		assertTrue(dirty.evidence().startsWith(SheetFailureReason.HEADER_NOT_FOUND.name()));
		assertEquals(SheetStatus.READY, store.sheets.get(1).status());
		assertEquals(List.of("drop:x7s0", "drop:x7s1", "create:x7s1:2", "insert:x7s1:1"), gateway.calls);
		assertEquals(1, result.readyCount());
		assertEquals(1, result.failedCount());
	}

	@Test
	void failsSheetWhenRowsExceedLimit() {
		ExcelSheetIngestor limited = new ExcelSheetIngestor(parser, gateway, store, 2, MAX_COLUMNS);
		parser.sheet(0, "销售", regularSample(),
				List.of(List.of("华东", "100"), List.of("华南", "200"), List.of("华北", "300")));

		ExcelIngestionResult result = limited.ingest(7, new byte[0]);

		SheetRecord record = store.sheets.get(0);
		assertEquals(SheetStatus.FAILED, record.status());
		assertTrue(record.evidence().startsWith(SheetFailureReason.TOO_MANY_ROWS.name()));
		assertEquals(2, record.rowCount());
		assertEquals(List.of("drop:x7s0", "create:x7s0:2", "drop:x7s0"), gateway.calls);
		assertFalse(result.anyReady());
	}

	@Test
	void dropsTableWhenInstallFails() {
		gateway.failInsert = true;
		parser.sheet(0, "销售", regularSample(), List.of(List.of("华东", "100")));

		ingestor.ingest(7, new byte[0]);

		SheetRecord record = store.sheets.get(0);
		assertEquals(SheetStatus.FAILED, record.status());
		assertTrue(record.evidence().startsWith(SheetFailureReason.INSTALL_FAILED.name()));
		assertEquals(List.of("drop:x7s0", "create:x7s0:2", "drop:x7s0"), gateway.calls);
	}

	@Test
	void dropsTableWhenCreateFails() {
		gateway.failCreate = true;
		parser.sheet(0, "销售", regularSample(), List.of(List.of("华东", "100")));

		ingestor.ingest(7, new byte[0]);

		assertEquals(SheetStatus.FAILED, store.sheets.get(0).status());
		assertEquals(List.of("drop:x7s0", "drop:x7s0"), gateway.calls);
	}

	@Test
	void failsSheetWhenReadThrowsAndKeepsOthers() {
		parser.sheet(0, "坏表", regularSample(), List.of());
		parser.broken.add(0);
		parser.sheet(1, "销售", regularSample(), List.of(List.of("华东", "100")));

		ingestor.ingest(7, new byte[0]);

		assertEquals(SheetStatus.FAILED, store.sheets.get(0).status());
		assertTrue(store.sheets.get(0).evidence().startsWith(SheetFailureReason.INSTALL_FAILED.name()));
		assertEquals(SheetStatus.READY, store.sheets.get(1).status());
	}

	@Test
	void writesInBatchesOfFiveHundred() {
		List<List<String>> rows = new ArrayList<>();
		for (int index = 0; index < 1200; index++) {
			rows.add(List.of("行" + index, "1"));
		}
		parser.sheet(0, "销售", regularSample(), rows);

		ingestor.ingest(7, new byte[0]);

		assertEquals(List.of("insert:x7s0:500", "insert:x7s0:500", "insert:x7s0:200"),
				gateway.calls.stream().filter(call -> call.startsWith("insert")).toList());
		assertEquals(1200, store.sheets.get(0).rowCount());
	}

	@Test
	void rerunDropsBeforeCreateAndReplacesMetadata() {
		parser.sheet(0, "销售", regularSample(), List.of(List.of("华东", "100")));

		ingestor.ingest(7, new byte[0]);
		ingestor.ingest(7, new byte[0]);

		assertEquals(List.of("drop:x7s0", "create:x7s0:2", "insert:x7s0:1", "drop:x7s0", "create:x7s0:2",
				"insert:x7s0:1"), gateway.calls);
		assertEquals(2, store.calls);
		assertEquals(1, store.sheets.size());
	}

	@Test
	void dropsTablesOfSheetsThatDisappearedOnRerun() {
		parser.sheet(0, "销售", regularSample(), List.of(List.of("华东", "100")));
		parser.sheet(1, "库存", regularSample(), List.of(List.of("螺丝", "5")));
		ingestor.ingest(7, new byte[0]);
		gateway.calls.clear();

		parser.keepOnly(0);
		ingestor.ingest(7, new byte[0]);

		assertTrue(gateway.calls.contains("drop:x7s1"));
		assertEquals(1, store.sheets.size());
	}

	@Test
	void keepsFirstFiveSampleRowsForSummary() {
		parser.sheet(0, "销售", regularSample(),
				List.of(List.of("行1", "1"), List.of("行2", "2"), List.of("行3", "3"), List.of("行4", "4"),
						List.of("行5", "5"), List.of("行6", "6")));

		ExcelIngestionResult result = ingestor.ingest(7, new byte[0]);

		SheetRecord record = result.sheets().get(0);
		assertEquals(5, record.sampleRows().size());
		assertEquals("行1", record.sampleRows().get(0).get(0));
		assertEquals("行5", record.sampleRows().get(4).get(0));
	}

	@Test
	void rejectsSheetWhenDataGrowsColumnsOutsideAnalysisRange() {
		parser.sheet(0, "销售", regularSample(), List.of(List.of("华东", "100")));
		parser.shapeChanged.add(0);

		ingestor.ingest(7, new byte[0]);

		SheetRecord record = store.sheets.get(0);
		assertEquals(SheetStatus.FAILED, record.status());
		assertTrue(record.evidence().startsWith(SheetFailureReason.COLUMN_TYPE_INCONSISTENT.name()));
		assertEquals(List.of("drop:x7s0", "create:x7s0:2", "drop:x7s0"), gateway.calls);
	}

	private static List<SampleRow> regularSample() {
		return List.of(row(1, text("地区"), text("金额")),
				row(2, text("华东"), new SheetCell(CellKind.NUMBER, "100", new BigDecimal("100"), "General", true)));
	}

	private static SampleRow row(int rowNo, SheetCell... cells) {
		Map<Integer, SheetCell> map = new LinkedHashMap<>();
		for (int index = 0; index < cells.length; index++) {
			map.put(index, cells[index]);
		}
		return new SampleRow(rowNo, map);
	}

	private static SheetCell text(String value) {
		return new SheetCell(CellKind.TEXT, value, null, null, true);
	}

	private static final class FakeParser implements ExcelSheetParser {

		private final List<SheetRef> sheets = new ArrayList<>();

		private final Map<Integer, List<SampleRow>> samples = new HashMap<>();

		private final Map<Integer, List<List<String>>> rows = new HashMap<>();

		private final Set<Integer> broken = new HashSet<>();

		private final Set<Integer> shapeChanged = new HashSet<>();

		private void sheet(int index, String name, List<SampleRow> sample, List<List<String>> data) {
			sheets.add(new SheetRef(index, name));
			samples.put(index, sample);
			rows.put(index, data);
		}

		private void keepOnly(int index) {
			sheets.removeIf(sheet -> sheet.index() != index);
		}

		@Override
		public List<SheetRef> sheets(byte[] content) {
			return sheets;
		}

		@Override
		public List<SampleRow> sample(byte[] content, int sheetIndex) {
			if (broken.contains(sheetIndex)) {
				throw new IllegalStateException("unreadable");
			}
			return samples.getOrDefault(sheetIndex, List.of());
		}

		@Override
		public void stream(byte[] content, int sheetIndex, int headerRowNo, int columnCount, RowSink sink) {
			if (shapeChanged.contains(sheetIndex)) {
				throw new SheetShapeException("记录行出现表头分析范围外的列");
			}
			int rowNo = headerRowNo + 1;
			for (List<String> values : rows.getOrDefault(sheetIndex, List.of())) {
				sink.accept(rowNo++, values);
			}
		}

	}

	private static final class FakeGateway implements SheetTableGateway {

		private final List<String> calls = new ArrayList<>();

		private boolean failInsert;

		private boolean failCreate;

		@Override
		public void drop(String tableName) {
			calls.add("drop:" + tableName);
		}

		@Override
		public void create(String tableName, int columnCount) {
			if (failCreate) {
				throw new IllegalStateException("ddl");
			}
			calls.add("create:" + tableName + ":" + columnCount);
		}

		@Override
		public void insert(String tableName, int columnCount, List<Object[]> rows) {
			if (failInsert) {
				throw new IllegalStateException("insert");
			}
			calls.add("insert:" + tableName + ":" + rows.size());
		}

	}

	private static final class FakeStore implements ExcelSheetStore {

		private long documentId;

		private List<SheetRecord> sheets = List.of();

		private int calls;

		@Override
		public List<String> tableNames(long documentId) {
			return sheets.stream()
				.map(SheetRecord::tableName)
				.filter(Objects::nonNull)
				.toList();
		}

		@Override
		public void replaceAll(long documentId, List<SheetRecord> sheets) {
			this.documentId = documentId;
			this.sheets = List.copyOf(sheets);
			this.calls++;
		}

		@Override
		public void deleteByDocument(long documentId) {
			this.sheets = List.of();
		}

	}

}
