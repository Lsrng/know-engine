package cn.gzhu.know.excel;

/**
 * 列元数据里的推断类型，对应 {@code excel_column.inferred_type}。
 */
public enum InferredType {

	NUMBER,

	DATE,

	TEXT;

	public static InferredType of(CellKind kind) {
		return switch (kind) {
			case NUMBER -> NUMBER;
			case DATE -> DATE;
			default -> TEXT;
		};
	}

}
