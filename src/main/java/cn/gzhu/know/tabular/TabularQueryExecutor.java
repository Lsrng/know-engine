package cn.gzhu.know.tabular;

import java.util.List;

/**
 * 受控 SQL 的只读执行边界：查询强制上限 200 行，另提供最多 3 行样例供 prompt 使用。
 */
public interface TabularQueryExecutor {

	int MAX_RESULT_ROWS = 200;

	/**
	 * 执行已通过 AST 校验的单条 SELECT；外层强制包一层 LIMIT 200。
	 */
	QueryResult execute(String sql);

	/**
	 * 读取物理表前若干行样例，用于生成 SQL 的 prompt。
	 */
	List<List<String>> sampleRows(String tableName, List<String> columnKeys, int limit);

}
