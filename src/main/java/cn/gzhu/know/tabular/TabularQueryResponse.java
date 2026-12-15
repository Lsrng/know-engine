package cn.gzhu.know.tabular;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 表格问答响应：answer 是一句说明，columns/rows 是实际结果表，tables 是命中的候选表。
 */
public record TabularQueryResponse(String answer, String sql, List<String> columns, List<List<Object>> rows,
		int rowCount, boolean truncated, List<String> tables) {

	public TabularQueryResponse {
		columns = List.copyOf(columns);
		List<List<Object>> copiedRows = new ArrayList<>(rows.size());
		for (List<Object> row : rows) {
			copiedRows.add(Collections.unmodifiableList(new ArrayList<>(row)));
		}
		rows = List.copyOf(copiedRows);
		tables = List.copyOf(tables);
	}

}
