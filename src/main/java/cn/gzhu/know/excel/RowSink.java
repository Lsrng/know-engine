package cn.gzhu.know.excel;

import java.util.List;

/**
 * 第二遍读的行消费者，{@code values} 长度等于建表时的列数，空单元格为 null。
 */
@FunctionalInterface
public interface RowSink {

	void accept(int rowNo, List<String> values);

}
