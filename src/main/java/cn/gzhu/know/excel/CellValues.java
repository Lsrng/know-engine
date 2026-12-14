package cn.gzhu.know.excel;

import java.math.BigDecimal;
import java.util.Locale;

import org.apache.fesod.sheet.enums.CellDataTypeEnum;
import org.apache.fesod.sheet.metadata.data.DataFormatData;
import org.apache.fesod.sheet.metadata.data.ReadCellData;
import org.apache.fesod.sheet.util.DateUtils;
import org.apache.fesod.sheet.util.NumberDataFormatterUtils;

/**
 * 把 Fesod 读到的单元格转成落库用的显示文本。
 *
 * <p>
 * 格式可用时按格式串渲染（百分比、千分位、日期）；读不到格式时退回 {@code numberValue} 原值，
 * 并置 {@code formatAvailable=false}，由 {@link SheetHeaderDetector} 决定是否整表拒收。
 * 数值一律 {@code stripTrailingZeros().toPlainString()}，否则整数 {@code 100} 会退化成 {@code 1E+2}。
 */
public final class CellValues {

	private CellValues() {
	}

	public static SheetCell of(ReadCellData<?> cell) {
		if (cell == null || cell.getType() == null || cell.getType() == CellDataTypeEnum.EMPTY) {
			return SheetCell.empty();
		}
		CellDataTypeEnum type = cell.getType();
		if (type == CellDataTypeEnum.NUMBER || type == CellDataTypeEnum.DATE) {
			return number(cell);
		}
		String text = type == CellDataTypeEnum.BOOLEAN ? String.valueOf(cell.getBooleanValue()) : cell.getStringValue();
		if (text == null || text.isBlank()) {
			return SheetCell.empty();
		}
		return new SheetCell(CellKind.TEXT, text, null, null, true);
	}

	public static String plain(BigDecimal value) {
		return value.stripTrailingZeros().toPlainString();
	}

	private static SheetCell number(ReadCellData<?> cell) {
		BigDecimal value = cell.getNumberValue();
		if (value == null) {
			return SheetCell.empty();
		}
		DataFormatData format = cell.getDataFormatData();
		String pattern = format == null ? null : format.getFormat();
		boolean available = format != null && format.getIndex() != null && pattern != null && !pattern.isEmpty();
		String text = available ? NumberDataFormatterUtils.format(value, format.getIndex(), pattern, Boolean.FALSE,
				Locale.CHINA, Boolean.FALSE) : plain(value);
		CellKind kind = available && DateUtils.isADateFormat(format.getIndex(), pattern) ? CellKind.DATE
				: CellKind.NUMBER;
		return new SheetCell(kind, text, value, available ? pattern : null, available);
	}

}
