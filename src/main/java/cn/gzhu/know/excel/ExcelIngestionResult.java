package cn.gzhu.know.excel;

import java.util.List;

/**
 * 一份 Excel 的结构化结果，供摘要 Markdown 与文档状态推进使用。
 */
public record ExcelIngestionResult(long documentId, List<SheetRecord> sheets) {

	public ExcelIngestionResult {
		sheets = List.copyOf(sheets);
	}

	public boolean anyReady() {
		return sheets.stream().anyMatch(SheetRecord::ready);
	}

	public long readyCount() {
		return sheets.stream().filter(SheetRecord::ready).count();
	}

	public long failedCount() {
		return sheets.size() - readyCount();
	}

	/**
	 * 已结构化表的列数合计，是格式缺失占比的分母。
	 */
	public int structuredColumnCount() {
		return sheets.stream().filter(SheetRecord::ready).mapToInt(SheetRecord::columnCount).sum();
	}

	/**
	 * 格式读不到的列数，用于每份文件的格式缺失度量。
	 */
	public int formatUnavailableColumns() {
		return sheets.stream()
			.flatMap(sheet -> sheet.columns().stream())
			.filter(column -> !column.formatAvailable())
			.mapToInt(column -> 1)
			.sum();
	}

}
