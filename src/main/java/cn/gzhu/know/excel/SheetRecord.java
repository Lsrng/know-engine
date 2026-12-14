package cn.gzhu.know.excel;

import java.util.List;

/**
 * 一张工作表的结构化结果，对应 {@code excel_sheet} 一行及其列元数据。
 *
 * @param tableName 物理表名；失败时为 null
 * @param rowCount 写入记录数；失败时为已写入行数
 * @param evidence 判定依据或失败原因码及其说明
 */
public record SheetRecord(int sheetIndex, String sheetName, String tableName, SheetStatus status, int rowCount,
		int columnCount, Integer headerRowNo, String evidence, List<ColumnMeta> columns) {

	public SheetRecord {
		columns = List.copyOf(columns);
	}

	public boolean ready() {
		return status == SheetStatus.READY;
	}

}
