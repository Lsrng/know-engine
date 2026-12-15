package cn.gzhu.know.tabular;

import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabularSqlValidatorTest {

	private static final Set<String> ALLOWED = Set.of("x1s0", "x2s0");

	@Test
	void acceptsSingleSelectOnWhitelistedTables() {
		String sql = "SELECT c1, SUM(CAST(c2 AS DECIMAL(18,2))) AS total FROM x1s0 WHERE c3 = '华东' GROUP BY c1";

		TabularSqlValidator.ValidationResult result = TabularSqlValidator.validate(sql, ALLOWED);

		assertTrue(result.valid());
		assertEquals(sql, result.sql());
	}

	@Test
	void acceptsQualifiedTabularSchemaAndJoins() {
		assertTrue(TabularSqlValidator.validate("SELECT c1 FROM know_tabular.x1s0", ALLOWED).valid());
		assertTrue(TabularSqlValidator
			.validate("SELECT a.c1, b.c1 FROM x1s0 a JOIN know_tabular.x2s0 b ON a.c1 = b.c1", ALLOWED)
			.valid());
		assertTrue(TabularSqlValidator.validate("SELECT c1 FROM `x1s0`", ALLOWED).valid());
	}

	@Test
	void stripsTrailingSemicolonAndCodeFence() {
		assertEquals("SELECT c1 FROM x1s0", TabularSqlValidator.validate("SELECT c1 FROM x1s0;", ALLOWED).sql());
		assertTrue(TabularSqlValidator.validate("```sql\nSELECT c1 FROM x1s0\n```", ALLOWED).valid());
	}

	@Test
	void rejectsBlankAndUnparseableSql() {
		assertFalse(TabularSqlValidator.validate(null, ALLOWED).valid());
		assertFalse(TabularSqlValidator.validate("   ", ALLOWED).valid());
		assertFalse(TabularSqlValidator.validate("SELECT FROM", ALLOWED).valid());
	}

	@Test
	void rejectsNonSelectStatements() {
		for (String sql : new String[] { "UPDATE x1s0 SET c1 = 'a'", "DELETE FROM x1s0",
				"INSERT INTO x1s0 (c1) VALUES ('a')", "DROP TABLE x1s0", "CREATE TABLE y (a INT)" }) {
			TabularSqlValidator.ValidationResult result = TabularSqlValidator.validate(sql, ALLOWED);
			assertFalse(result.valid(), sql);
			assertEquals(TabularSqlValidator.REASON_NOT_SELECT, result.reason(), sql);
		}
	}

	@Test
	void rejectsTablesOutsideWhitelist() {
		for (String sql : new String[] { "SELECT c1 FROM x9s9", "SELECT c1 FROM know_tabular.x9s9",
				"SELECT c1 FROM other.x1s0", "SELECT c1 FROM x1s0 JOIN x9s9 ON x1s0.c1 = x9s9.c1" }) {
			TabularSqlValidator.ValidationResult result = TabularSqlValidator.validate(sql, ALLOWED);
			assertFalse(result.valid(), sql);
			assertEquals(TabularSqlValidator.REASON_TABLE_NOT_ALLOWED, result.reason(), sql);
		}
	}

	@Test
	void rejectsMultipleStatements() {
		for (String sql : new String[] { "SELECT c1 FROM x1s0; DROP TABLE x1s0",
				"SELECT c1 FROM x1s0; SELECT c1 FROM x2s0" }) {
			TabularSqlValidator.ValidationResult result = TabularSqlValidator.validate(sql, ALLOWED);
			assertFalse(result.valid(), sql);
			assertEquals(TabularSqlValidator.REASON_MULTIPLE, result.reason(), sql);
		}
	}

	@Test
	void rejectsSystemSchemas() {
		for (String sql : new String[] { "SELECT * FROM mysql.user", "SELECT * FROM information_schema.tables",
				"SELECT * FROM performance_schema.threads", "SELECT * FROM sys.sys_config",
				"SELECT c1 FROM x1s0 UNION SELECT c1 FROM mysql.user",
				"SELECT * FROM (SELECT * FROM mysql.user) t" }) {
			TabularSqlValidator.ValidationResult result = TabularSqlValidator.validate(sql, ALLOWED);
			assertFalse(result.valid(), sql);
			assertEquals(TabularSqlValidator.REASON_SYSTEM_SCHEMA, result.reason(), sql);
		}
	}

	@Test
	void rejectsIntoOutfile() {
		for (String sql : new String[] { "SELECT c1 FROM x1s0 INTO OUTFILE '/tmp/a'",
				"SELECT c1 FROM x1s0 INTO DUMPFILE '/tmp/a'", "select c1 from x1s0 into outfile '/tmp/a'" }) {
			TabularSqlValidator.ValidationResult result = TabularSqlValidator.validate(sql, ALLOWED);
			assertFalse(result.valid(), sql);
			assertEquals(TabularSqlValidator.REASON_INTO_OUTFILE, result.reason(), sql);
		}
	}

	@Test
	void allowsCteOnWhitelistedTableAndRejectsCteOnSystemTable() {
		assertTrue(TabularSqlValidator
			.validate("WITH t AS (SELECT c1 FROM x1s0) SELECT * FROM t", ALLOWED)
			.valid());
		assertFalse(TabularSqlValidator
			.validate("WITH t AS (SELECT * FROM mysql.user) SELECT * FROM t", ALLOWED)
			.valid());
	}

}
