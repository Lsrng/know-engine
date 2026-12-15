package cn.gzhu.know.tabular;

import java.util.ArrayList;
import java.util.List;

import cn.gzhu.know.excel.InferredType;

final class TabularFixtures {

	private TabularFixtures() {
	}

	static TabularTable table(String tableName, String... columnNames) {
		List<TabularColumn> columns = new ArrayList<>();
		for (int index = 0; index < columnNames.length; index++) {
			columns.add(new TabularColumn("c" + (index + 1), columnNames[index], InferredType.TEXT, null, null, true));
		}
		return new TabularTable(1L, 0, "工作表", tableName, 10, columns);
	}

	static TabularTable table(String sheetName, long documentId, int sheetIndex, String tableName, int rowCount,
			TabularColumn... columns) {
		return new TabularTable(documentId, sheetIndex, sheetName, tableName, rowCount, List.of(columns));
	}

	static TabularColumn column(String columnKey, String originalName, InferredType inferredType, String unit,
			String formatString, boolean formatAvailable) {
		return new TabularColumn(columnKey, originalName, inferredType, unit, formatString, formatAvailable);
	}

}
