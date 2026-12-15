package cn.gzhu.know.tabular;

import java.util.List;

/**
 * 一张已就绪的结构化表，来自 {@code excel_sheet.status='READY'} 与对应列元数据。
 */
public record TabularTable(long documentId, int sheetIndex, String sheetName, String tableName, int rowCount,
		List<TabularColumn> columns) {

	public TabularTable {
		columns = List.copyOf(columns);
	}

}
