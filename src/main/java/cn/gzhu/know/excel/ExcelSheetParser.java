package cn.gzhu.know.excel;

import java.util.List;

/**
 * Excel 解析边界：列出可见工作表、采样前若干行、按表头流式回放记录行。
 *
 * <p>
 * 两次读都从原字节重新打开流，内存占用只与采样行数和单行宽度有关，不缓存整表。
 */
public interface ExcelSheetParser {

	/**
	 * 可见工作表列表，隐藏工作表已被跳过；{@code index} 是工作簿内物理序号。
	 */
	List<SheetRef> sheets(byte[] content);

	/**
	 * 第一遍读：取工作表前 100 行做表头与类型判定。
	 */
	List<SampleRow> sample(byte[] content, int sheetIndex);

	/**
	 * 第二遍读：从表头下一行开始逐行回放，{@code values} 长度固定为 {@code columnCount}，空单元格为 null。
	 */
	void stream(byte[] content, int sheetIndex, int headerRowNo, int columnCount, RowSink sink);

}
