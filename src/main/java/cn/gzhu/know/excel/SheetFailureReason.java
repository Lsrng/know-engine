package cn.gzhu.know.excel;

/**
 * 工作表被拒收的原因码，写入 {@code excel_sheet.evidence} 的前缀。
 */
public enum SheetFailureReason {

	/** 前 10 行里定不出表头行，或表头列覆盖不住其下的数据列。 */
	HEADER_NOT_FOUND,

	/** 某列在采样中同类型占比低于 95%，按 TEXT 建表会写坏数据。 */
	COLUMN_TYPE_INCONSISTENT,

	/** 格式读不到且列名或取值区间表明单位不可判定，整表拒收以免答案差 100 倍。 */
	FORMAT_UNKNOWN,

	/** 记录行数超过 {@code excel.max-rows}。 */
	TOO_MANY_ROWS,

	/** 列数超过 {@code excel.max-columns}。 */
	TOO_MANY_COLUMNS,

	/** 工作表没有内容，或表头下没有记录行。 */
	EMPTY_SHEET,

	/** 工作表读取失败，或建表、批量写入失败；已回滚物理表。 */
	INSTALL_FAILED

}
