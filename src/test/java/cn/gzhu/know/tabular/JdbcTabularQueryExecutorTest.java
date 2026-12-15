package cn.gzhu.know.tabular;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcTabularQueryExecutorTest {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private JdbcTemplate jdbcTemplate;

	private JdbcTabularQueryExecutor executor;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:tabularquery" + SEQUENCE.incrementAndGet() + ";DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("CREATE SCHEMA IF NOT EXISTS know_tabular");
		executor = new JdbcTabularQueryExecutor(jdbcTemplate);
	}

	@Test
	void executesWrappedQueryWithLimitAndMarksTruncated() {
		jdbcTemplate.execute("CREATE TABLE know_tabular.x1s0 (row_no INT PRIMARY KEY, c1 TEXT)");
		List<Object[]> rows = new ArrayList<>();
		for (int index = 1; index <= 205; index++) {
			rows.add(new Object[] { index, String.valueOf(index) });
		}
		jdbcTemplate.batchUpdate("INSERT INTO know_tabular.x1s0 (row_no, c1) VALUES (?, ?)", rows);

		QueryResult result = executor.execute("SELECT c1 FROM know_tabular.x1s0 ORDER BY row_no;");

		assertEquals(200, result.rowCount());
		assertTrue(result.truncated());
		assertEquals(1, result.columns().size());
		assertEquals("c1", result.columns().get(0).toLowerCase());
		assertEquals("1", result.rows().get(0).get(0));
		assertEquals("200", result.rows().get(199).get(0));
	}

	@Test
	void returnsEmptyRowsAndMetadataForZeroRowQuery() throws Exception {
		jdbcTemplate.execute("CREATE TABLE know_tabular.x2s0 (row_no INT PRIMARY KEY, c1 TEXT)");

		QueryResult result = executor.execute("SELECT c1 FROM know_tabular.x2s0");

		assertTrue(result.rows().isEmpty());
		assertEquals(0, result.rowCount());
		assertFalse(result.truncated());
		assertEquals(1, result.columns().size());
		assertEquals("c1", result.columns().get(0).toLowerCase());
	}

	@Test
	void readsThreeSampleRowsOrderedByOriginalRowNo() {
		jdbcTemplate.execute("CREATE TABLE know_tabular.x3s0 (row_no INT PRIMARY KEY, c1 TEXT, c2 TEXT)");
		jdbcTemplate.update("INSERT INTO know_tabular.x3s0 (row_no, c1, c2) VALUES (2, 'b', NULL)");
		jdbcTemplate.update("INSERT INTO know_tabular.x3s0 (row_no, c1, c2) VALUES (1, 'a', 'x')");
		jdbcTemplate.update("INSERT INTO know_tabular.x3s0 (row_no, c1, c2) VALUES (3, 'c', 'y')");
		jdbcTemplate.update("INSERT INTO know_tabular.x3s0 (row_no, c1, c2) VALUES (4, 'd', 'z')");

		List<List<String>> samples = executor.sampleRows("x3s0", List.of("c1", "c2"), 10);

		assertEquals(3, samples.size());
		assertEquals(List.of("a", "x"), samples.get(0));
		assertEquals("b", samples.get(1).get(0));
		assertNull(samples.get(1).get(1));
		assertEquals(List.of("c", "y"), samples.get(2));
	}

	@Test
	void rejectsInvalidTableNameOrColumnKeyForSamples() {
		assertThrows(IllegalArgumentException.class, () -> executor.sampleRows("x1s0; DROP TABLE x1s0", List.of("c1"), 3));
		assertThrows(IllegalArgumentException.class, () -> executor.sampleRows("x1s0", List.of("c1 OR 1=1"), 3));
	}

	@Test
	void sampleValueNullIsPreserved() {
		jdbcTemplate.execute("CREATE TABLE know_tabular.x4s0 (row_no INT PRIMARY KEY, c1 TEXT)");
		jdbcTemplate.update("INSERT INTO know_tabular.x4s0 (row_no, c1) VALUES (1, NULL)");

		assertNull(executor.sampleRows("x4s0", List.of("c1"), 3).get(0).get(0));
	}

}
