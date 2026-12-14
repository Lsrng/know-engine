package cn.gzhu.know.excel;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SheetTableSqlProviderTest {

	@Test
	void buildsDropAgainstTabularSchema() {
		assertEquals("DROP TABLE IF EXISTS know_tabular.x1s0",
				SheetTableSqlProvider.drop(parameters("x1s0", 2)));
	}

	@Test
	void buildsCreateWithTextColumnsAndRowNumberPrimaryKey() {
		assertEquals("CREATE TABLE know_tabular.x1s0 (row_no INT NOT NULL, c1 TEXT, c2 TEXT, PRIMARY KEY (row_no))",
				SheetTableSqlProvider.create(parameters("x1s0", 2)));
	}

	@Test
	void buildsMultiRowInsertExpandedByForeach() {
		assertEquals("<script>INSERT INTO know_tabular.x1s0 (row_no, c1, c2) VALUES "
				+ "<foreach collection=\"rows\" item=\"row\" separator=\",\">"
				+ "(#{row.rowNo}, #{row.c1}, #{row.c2})</foreach></script>",
				SheetTableSqlProvider.insert(parameters("x1s0", 2)));
	}

	@Test
	void rejectsTableNameOutsideGeneratedShape() {
		assertThrows(IllegalArgumentException.class,
				() -> SheetTableSqlProvider.drop(parameters("x1s0; DROP TABLE document", 1)));
	}

	private static Map<String, Object> parameters(String tableName, int columnCount) {
		return Map.of("tableName", tableName, "columnCount", columnCount, "rows", List.of());
	}

}
