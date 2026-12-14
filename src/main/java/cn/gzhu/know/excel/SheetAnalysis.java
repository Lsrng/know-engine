package cn.gzhu.know.excel;

import java.util.List;

/**
 * 第一遍读（前 100 行）的判定结果：要么可以建表，要么带原因码拒收。
 *
 * @param columnCount 观察到的列数；失败时也给出，便于记录拒收时的形状
 * @param headerRowNo 判定出的表头行号，从 1 起；拒收时为 null
 * @param columns 列元数据，拒收时为空
 * @param failure 拒收原因码，可建表时为 null
 * @param evidence 判定依据或失败说明，不含单元格内容
 */
public record SheetAnalysis(int columnCount, Integer headerRowNo, List<ColumnMeta> columns,
		SheetFailureReason failure, String evidence) {

	public SheetAnalysis {
		columns = List.copyOf(columns);
	}

	public boolean ready() {
		return failure == null;
	}

}
