package cn.gzhu.know.excel;

import java.util.List;

/**
 * 工作表与列元数据的落库边界。重跑按文档整体替换，不留下重复行。
 */
public interface ExcelSheetStore {

	/**
	 * 该文档上一轮已落库的物理表名，用于清掉本轮不再存在的工作表留下的孤儿表。
	 */
	List<String> tableNames(long documentId);

	void replaceAll(long documentId, List<SheetRecord> sheets);

	void deleteByDocument(long documentId);

}
