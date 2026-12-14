package cn.gzhu.know.excel;

/**
 * 工作表的定位信息，{@code index} 是工作簿内的物理序号，从 0 起。
 */
public record SheetRef(int index, String name) {
}
