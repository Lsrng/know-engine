package cn.gzhu.know.excel;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 结构化表的建表与写入边界，与解析器分离，便于在不碰 MySQL 的前提下验证编排逻辑。
 */
public interface SheetTableGateway {

	/**
	 * 物理表名形状，由服务生成，不接受用户或模型输入。
	 */
	Pattern TABLE_NAME = Pattern.compile("x\\d+s\\d+");

	static String tableName(long documentId, int sheetIndex) {
		return "x" + documentId + "s" + sheetIndex;
	}

	/**
	 * 删除物理表，表不存在时也成功。重跑与失败回滚都走它。
	 */
	void drop(String tableName);

	/**
	 * 建表：{@code row_no} 主键 + {@code c1..cN} 全部 TEXT。
	 */
	void create(String tableName, int columnCount);

	/**
	 * 批量写入；每个元素是 {@code [row_no, c1, ..., cN]}，空单元格为 null。
	 */
	void insert(String tableName, int columnCount, List<Object[]> rows);

}
