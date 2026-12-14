package cn.gzhu.know.excel;

import java.util.List;

/**
 * 一列的元数据，对应 {@code excel_column} 一行，也是生成 SQL 时模型能看到的列描述。
 *
 * @param columnKey 物理列名 c1..cN
 * @param columnIndex 工作表内列序，从 0 起
 * @param originalName 表头原文；空表头为 null
 * @param unit 从列名括号内提取的单位，如 万元
 * @param formatString 采样到的数字格式串，读不到时为 null
 * @param formatAvailable 该列是否读到格式，是后续所有格式兜底的唯一依据
 * @param sampleValues 前若干个非空显示文本
 */
public record ColumnMeta(String columnKey, int columnIndex, String originalName, InferredType inferredType,
		String unit, String formatString, boolean formatAvailable, List<String> sampleValues) {

	public ColumnMeta {
		sampleValues = List.copyOf(sampleValues);
	}

}
