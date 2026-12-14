package cn.gzhu.know.excel;

import java.math.BigDecimal;

/**
 * 一个采样单元格：判定类型、落库用的显示文本、原始数值与格式信息。
 *
 * @param kind 判定类型；空单元格为 {@link CellKind#EMPTY}
 * @param displayText 显示文本，落库直接用它；空单元格为 null
 * @param number 数字或日期的原始数值；非数值为 null
 * @param formatString 数字格式串，读不到时为 null
 * @param formatAvailable 是否读到格式；false 表示显示文本已失真，百分比与日期不可信
 */
public record SheetCell(CellKind kind, String displayText, BigDecimal number, String formatString,
		boolean formatAvailable) {

	public static SheetCell empty() {
		return new SheetCell(CellKind.EMPTY, null, null, null, true);
	}

	public boolean present() {
		return kind != CellKind.EMPTY;
	}

}
