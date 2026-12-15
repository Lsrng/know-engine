package cn.gzhu.know.excel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 一张工作表的结构化结果，对应 {@code excel_sheet} 一行及其列元数据。
 *
 * @param tableName 物理表名；失败时为 null
 * @param rowCount 写入记录数；失败时为已写入行数
 * @param evidence 判定依据或失败原因码及其说明
 * @param sampleRows 前 5 行记录行，供表结构摘要展示；失败时为空
 */
public record SheetRecord(int sheetIndex, String sheetName, String tableName, SheetStatus status, int rowCount,
		int columnCount, Integer headerRowNo, String evidence, List<ColumnMeta> columns,
		List<List<String>> sampleRows) {

	public SheetRecord {
		columns = List.copyOf(columns);
		List<List<String>> copiedRows = new ArrayList<>(sampleRows.size());
		for (List<String> row : sampleRows) {
			copiedRows.add(Collections.unmodifiableList(new ArrayList<>(row)));
		}
		sampleRows = List.copyOf(copiedRows);
	}

	public boolean ready() {
		return status == SheetStatus.READY;
	}

}
