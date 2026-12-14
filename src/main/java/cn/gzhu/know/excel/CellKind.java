package cn.gzhu.know.excel;

/**
 * 采样单元格的判定类型。{@link #EMPTY} 只出现在采样里，列元数据的推断类型不会取到它。
 */
public enum CellKind {

	EMPTY,

	NUMBER,

	DATE,

	TEXT

}
