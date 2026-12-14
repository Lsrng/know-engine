package cn.gzhu.know.excel;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 采样里的一行，{@code rowNo} 是原工作表行号，从 1 起。
 */
public record SampleRow(int rowNo, Map<Integer, SheetCell> cells) {

	public SampleRow {
		cells = Collections.unmodifiableMap(new LinkedHashMap<>(cells));
	}

	public SheetCell cell(int columnIndex) {
		return cells.getOrDefault(columnIndex, SheetCell.empty());
	}

	public boolean present(int columnIndex) {
		return cell(columnIndex).present();
	}

}
