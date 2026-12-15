package cn.gzhu.know.tabular;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 只读查询结果：列标签与行数据分离，表格按行序返回，单元格允许为 null。
 */
public record QueryResult(List<String> columns, List<List<Object>> rows, boolean truncated) {

	public QueryResult {
		columns = List.copyOf(columns);
		rows = rows.stream()
			.map(row -> Collections.unmodifiableList(new ArrayList<>(row)))
			.toList();
	}

	public int rowCount() {
		return rows.size();
	}

}
