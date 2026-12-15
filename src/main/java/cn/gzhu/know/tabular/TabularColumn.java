package cn.gzhu.know.tabular;

import cn.gzhu.know.excel.InferredType;

/**
 * 一列的元数据视图，来自 {@code excel_column}，也是生成 SQL 时 prompt 里的列描述。
 *
 * @param formatAvailable 是否读到格式；false 时百分比与日期可能已失真
 */
public record TabularColumn(String columnKey, String originalName, InferredType inferredType, String unit,
		String formatString, boolean formatAvailable) {
}
