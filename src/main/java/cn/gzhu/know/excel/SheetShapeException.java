package cn.gzhu.know.excel;

/**
 * 记录行出现表头分析范围外的非空列：第一遍只采样前 100 行，样本之外的列无处安放，
 * 静默丢弃会丢数据，因此整表拒收。
 */
public class SheetShapeException extends RuntimeException {

	public SheetShapeException(String message) {
		super(message);
	}

}
