package cn.gzhu.know.excel;

import java.util.Map;

/**
 * 动态表名与列数的 SQL 生成，由 {@link SheetTableMapper} 的 Provider 注解引用。
 *
 * <p>
 * 批量插入用 MyBatis 的 {@code foreach} 展开成一条多值 INSERT，500 行只发一次；列宽上限 40，
 * 单条语句的占位符不会逼近 MySQL 的 65535 上限。
 */
public final class SheetTableSqlProvider {

	private SheetTableSqlProvider() {
	}

	public static String drop(Map<String, Object> parameters) {
		return "DROP TABLE IF EXISTS " + SheetTables.qualify(tableName(parameters));
	}

	public static String create(Map<String, Object> parameters) {
		int columnCount = columnCount(parameters);
		StringBuilder sql = new StringBuilder("CREATE TABLE ").append(SheetTables.qualify(tableName(parameters)))
			.append(" (row_no INT NOT NULL");
		for (int index = 1; index <= columnCount; index++) {
			sql.append(", c").append(index).append(" TEXT");
		}
		return sql.append(", PRIMARY KEY (row_no))").toString();
	}

	public static String insert(Map<String, Object> parameters) {
		int columnCount = columnCount(parameters);
		StringBuilder sql = new StringBuilder("<script>INSERT INTO ")
			.append(SheetTables.qualify(tableName(parameters)))
			.append(" (")
			.append(SheetTables.columns(columnCount))
			.append(") VALUES ")
			.append("<foreach collection=\"rows\" item=\"row\" separator=\",\">(");
		for (int index = 0; index <= columnCount; index++) {
			if (index > 0) {
				sql.append(", ");
			}
			sql.append("#{row.").append(SheetTables.valueKey(index)).append('}');
		}
		return sql.append(")</foreach></script>").toString();
	}

	private static String tableName(Map<String, Object> parameters) {
		return (String) parameters.get("tableName");
	}

	private static int columnCount(Map<String, Object> parameters) {
		return (Integer) parameters.get("columnCount");
	}

}
