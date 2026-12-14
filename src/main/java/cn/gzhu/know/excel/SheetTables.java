package cn.gzhu.know.excel;

/**
 * 结构化表的命名规则：库名、表名校验、物理列键与批量插入的参数键都只在这里定义一次。
 */
final class SheetTables {

	static final String SCHEMA = "know_tabular";

	private SheetTables() {
	}

	/**
	 * 校验表名形状并原样返回；表名与列名全部由服务生成，不接受用户或模型输入。
	 */
	static String require(String tableName) {
		if (tableName == null || !SheetTableGateway.TABLE_NAME.matcher(tableName).matches()) {
			throw new IllegalArgumentException("非法表名");
		}
		return tableName;
	}

	static String qualify(String tableName) {
		return SCHEMA + "." + require(tableName);
	}

	static String columns(int columnCount) {
		StringBuilder columns = new StringBuilder("row_no");
		for (int index = 1; index <= columnCount; index++) {
			columns.append(", c").append(index);
		}
		return columns.toString();
	}

	/**
	 * 批量插入时的参数键：第 0 个是原工作表行号，其余按列序对应 c1..cN。
	 */
	static String valueKey(int index) {
		return index == 0 ? "rowNo" : "c" + index;
	}

}
