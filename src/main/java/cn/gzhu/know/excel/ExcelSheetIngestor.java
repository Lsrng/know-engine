package cn.gzhu.know.excel;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 把 Excel 的每张规整工作表复制成 {@code know_tabular} 里的一张物理表，并写入工作表与列元数据。
 *
 * <p>
 * 两遍读：第一遍只取前 100 行判定表头与列类型，判定失败即停、不建表；第二遍从表头下一行流式写入。
 * 写入顺序是先 DDL 后数据，DDL 有隐式提交，因此"建表 → 分批写入 → 全部成功才置 READY"，
 * 中途失败删表并置 FAILED。
 */
@Service
public class ExcelSheetIngestor {

	private static final Logger log = LoggerFactory.getLogger(ExcelSheetIngestor.class);

	static final int BATCH_SIZE = 500;

	static final int SAMPLE_ROW_LIMIT = 5;

	static final int EVIDENCE_MAX = 512;

	private final ExcelSheetParser parser;

	private final SheetTableGateway gateway;

	private final ExcelSheetStore store;

	private final int maxRows;

	private final int maxColumns;

	public ExcelSheetIngestor(ExcelSheetParser parser, SheetTableGateway gateway, ExcelSheetStore store,
			@Value("${excel.max-rows:50000}") int maxRows, @Value("${excel.max-columns:40}") int maxColumns) {
		this.parser = parser;
		this.gateway = gateway;
		this.store = store;
		this.maxRows = maxRows;
		this.maxColumns = maxColumns;
	}

	public ExcelIngestionResult ingest(long documentId, byte[] content) {
		List<String> previousTables = store.tableNames(documentId);
		List<SheetRecord> records = new ArrayList<>();
		for (SheetRef sheet : parser.sheets(content)) {
			records.add(ingestSheet(documentId, content, sheet));
		}
		store.replaceAll(documentId, records);
		ExcelIngestionResult result = new ExcelIngestionResult(documentId, records);
		dropStaleTables(documentId, previousTables, records);
		logSummary(result);
		return result;
	}

	private SheetRecord ingestSheet(long documentId, byte[] content, SheetRef sheet) {
		String tableName = SheetTableGateway.tableName(documentId, sheet.index());
		SheetAnalysis analysis;
		try {
			analysis = SheetHeaderDetector.detect(parser.sample(content, sheet.index()), maxColumns);
		}
		catch (RuntimeException ex) {
			// 单张工作表读不动只拒收这一张，其他工作表继续，因此按可恢复失败记 warn。
			log.warn("Excel 工作表拒收: documentId={}, sheetIndex={}, reason={}, rows={}, columns={}, error={}",
					documentId, sheet.index(), SheetFailureReason.INSTALL_FAILED, 0, 0, ex.getClass().getSimpleName());
			dropQuietly(documentId, sheet.index(), tableName);
			return failed(sheet, 0, 0, SheetFailureReason.INSTALL_FAILED, "工作表读取失败");
		}
		if (!analysis.ready()) {
			// 重跑时上一轮可能留下物理表，拒收也要清掉，避免孤儿表被查询到。
			dropQuietly(documentId, sheet.index(), tableName);
			log.warn("Excel 工作表拒收: documentId={}, sheetIndex={}, reason={}, rows={}, columns={}", documentId,
					sheet.index(), analysis.failure(), 0, analysis.columnCount());
			return failed(sheet, 0, analysis.columnCount(), analysis.failure(), analysis.evidence());
		}

		BatchRowSink sink = new BatchRowSink(tableName, analysis.columnCount());
		try {
			gateway.drop(tableName);
			gateway.create(tableName, analysis.columnCount());
			parser.stream(content, sheet.index(), analysis.headerRowNo(), analysis.columnCount(), sink);
			sink.flush();
		}
		catch (TooManyRowsException ex) {
			dropQuietly(documentId, sheet.index(), tableName);
			log.warn("Excel 工作表拒收: documentId={}, sheetIndex={}, reason={}, rows={}, columns={}", documentId,
					sheet.index(), SheetFailureReason.TOO_MANY_ROWS, sink.rows(), analysis.columnCount());
			return failed(sheet, sink.rows(), analysis.columnCount(), SheetFailureReason.TOO_MANY_ROWS,
					"记录行数超过上限 " + maxRows);
		}
		catch (SheetShapeException ex) {
			dropQuietly(documentId, sheet.index(), tableName);
			log.warn("Excel 工作表拒收: documentId={}, sheetIndex={}, reason={}, rows={}, columns={}", documentId,
					sheet.index(), SheetFailureReason.COLUMN_TYPE_INCONSISTENT, sink.rows(), analysis.columnCount());
			return failed(sheet, sink.rows(), analysis.columnCount(), SheetFailureReason.COLUMN_TYPE_INCONSISTENT,
					ex.getMessage());
		}
		catch (RuntimeException ex) {
			dropQuietly(documentId, sheet.index(), tableName);
			log.error("Excel 工作表写入失败: documentId={}, sheetIndex={}, reason={}, rows={}, columns={}, error={}",
					documentId, sheet.index(), SheetFailureReason.INSTALL_FAILED, sink.rows(), analysis.columnCount(),
					ex.getClass().getSimpleName());
			return failed(sheet, sink.rows(), analysis.columnCount(), SheetFailureReason.INSTALL_FAILED, "建表或写入失败");
		}

		log.info("Excel 工作表结构化完成: documentId={}, sheetIndex={}, rows={}, columns={}", documentId,
				sheet.index(), sink.rows(), analysis.columnCount());
		return new SheetRecord(sheet.index(), sheet.name(), tableName, SheetStatus.READY, sink.rows(),
				analysis.columnCount(), analysis.headerRowNo(), truncate(analysis.evidence()), analysis.columns(),
				sink.samples());
	}

	private SheetRecord failed(SheetRef sheet, int rowCount, int columnCount, SheetFailureReason reason,
			String detail) {
		return new SheetRecord(sheet.index(), sheet.name(), null, SheetStatus.FAILED, rowCount, columnCount, null,
				truncate(reason.name() + ": " + detail), List.of(), List.of());
	}

	private String truncate(String text) {
		return text.length() <= EVIDENCE_MAX ? text : text.substring(0, EVIDENCE_MAX);
	}

	/**
	 * 上一轮 READY、本轮已不存在或被隐藏的工作表，其物理表没有元数据指认了，按 ADR-0009 一并删掉。
	 */
	private void dropStaleTables(long documentId, List<String> previousTables, List<SheetRecord> records) {
		List<String> current = records.stream().filter(SheetRecord::ready).map(SheetRecord::tableName).toList();
		for (String table : previousTables) {
			if (!current.contains(table)) {
				dropQuietly(documentId, -1, table);
			}
		}
	}

	private void dropQuietly(long documentId, int sheetIndex, String tableName) {
		try {
			gateway.drop(tableName);
		}
		catch (RuntimeException ex) {
			log.error("Excel 物理表清理失败: documentId={}, sheetIndex={}, table={}, error={}", documentId, sheetIndex,
					tableName, ex.getClass().getSimpleName());
		}
	}

	private void logSummary(ExcelIngestionResult result) {
		int columns = result.structuredColumnCount();
		int unavailable = result.formatUnavailableColumns();
		String ratio = columns == 0 ? "0%" : Math.round(unavailable * 100.0 / columns) + "%";
		log.info("Excel 文件结构化汇总: documentId={}, sheets={}, ready={}, failed={}, formatUnavailableColumns={}, "
				+ "formatUnavailableRatio={}", result.documentId(), result.sheets().size(), result.readyCount(),
				result.failedCount(), unavailable, ratio);
	}

	/**
	 * 分批写入：攒满 {@link #BATCH_SIZE} 行提交一次，超过 {@code excel.max-rows} 立即中止。
	 */
	private final class BatchRowSink implements RowSink {

		private final String tableName;

		private final int columnCount;

		private final List<Object[]> batch = new ArrayList<>(BATCH_SIZE);

		private final List<List<String>> samples = new ArrayList<>(SAMPLE_ROW_LIMIT);

		private int rows;

		private BatchRowSink(String tableName, int columnCount) {
			this.tableName = tableName;
			this.columnCount = columnCount;
		}

		@Override
		public void accept(int rowNo, List<String> values) {
			if (rows >= maxRows) {
				throw new TooManyRowsException();
			}
			if (samples.size() < SAMPLE_ROW_LIMIT) {
				samples.add(new ArrayList<>(values));
			}
			Object[] row = new Object[columnCount + 1];
			row[0] = rowNo;
			for (int index = 0; index < columnCount; index++) {
				row[index + 1] = index < values.size() ? values.get(index) : null;
			}
			batch.add(row);
			rows++;
			if (batch.size() >= BATCH_SIZE) {
				flush();
			}
		}

		private void flush() {
			if (batch.isEmpty()) {
				return;
			}
			gateway.insert(tableName, columnCount, batch);
			batch.clear();
		}

		private int rows() {
			return rows;
		}

		private List<List<String>> samples() {
			return samples;
		}

	}

	private static final class TooManyRowsException extends RuntimeException {

	}

}
