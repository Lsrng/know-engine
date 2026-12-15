package cn.gzhu.know.tabular;

import java.util.List;

/**
 * 只读的结构化表目录边界，查询侧只看到状态为 READY 的工作表。
 */
public interface TabularCatalog {

	List<TabularTable> readyTables();

}
