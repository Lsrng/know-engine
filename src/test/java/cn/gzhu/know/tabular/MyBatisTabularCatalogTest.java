package cn.gzhu.know.tabular;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import cn.gzhu.know.excel.ExcelColumnMapper;
import cn.gzhu.know.excel.ExcelSheetMapper;
import cn.gzhu.know.excel.InferredType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyBatisTabularCatalogTest {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private JdbcTemplate jdbcTemplate;

	private MyBatisTabularCatalog catalog;

	@BeforeEach
	void setUp() throws Exception {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:tabularcatalog" + SEQUENCE.incrementAndGet() + ";DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("CREATE TABLE excel_sheet (id BIGINT AUTO_INCREMENT PRIMARY KEY, document_id BIGINT, "
				+ "sheet_index INT, sheet_name VARCHAR(255), table_name VARCHAR(64), status VARCHAR(16), "
				+ "row_count INT, column_count INT, header_row_no INT, evidence VARCHAR(512), created_at TIMESTAMP)");
		jdbcTemplate.execute("CREATE TABLE excel_column (id BIGINT AUTO_INCREMENT PRIMARY KEY, sheet_id BIGINT, "
				+ "column_key VARCHAR(16), column_index INT, original_name VARCHAR(255), inferred_type VARCHAR(16), "
				+ "unit VARCHAR(32), format_string VARCHAR(128), format_available BOOLEAN, "
				+ "sample_values VARCHAR(512), created_at TIMESTAMP)");
		jdbcTemplate.execute("CREATE TABLE document (id BIGINT PRIMARY KEY, deleted_at TIMESTAMP NULL)");
		jdbcTemplate.update("INSERT INTO document (id, deleted_at) VALUES (10, NULL)");

		jdbcTemplate.update("INSERT INTO excel_sheet (document_id, sheet_index, sheet_name, table_name, status, "
				+ "row_count, column_count, header_row_no, evidence, created_at) VALUES "
				+ "(10, 1, '库存', 'x10s1', 'READY', 5, 2, 1, 'ok', CURRENT_TIMESTAMP)");
		jdbcTemplate.update("INSERT INTO excel_sheet (document_id, sheet_index, sheet_name, table_name, status, "
				+ "row_count, column_count, header_row_no, evidence, created_at) VALUES "
				+ "(11, 0, '说明', NULL, 'FAILED', 0, 1, NULL, 'HEADER_NOT_FOUND', CURRENT_TIMESTAMP)");
		Long readyId = jdbcTemplate.queryForObject("SELECT id FROM excel_sheet WHERE status='READY'", Long.class);
		jdbcTemplate.update("INSERT INTO excel_column (sheet_id, column_key, column_index, original_name, "
				+ "inferred_type, unit, format_string, format_available, sample_values, created_at) VALUES "
				+ "(?, 'c2', 1, '金额', 'NUMBER', '万元', '#,##0.00', TRUE, '1,234', CURRENT_TIMESTAMP)",
				readyId);
		jdbcTemplate.update("INSERT INTO excel_column (sheet_id, column_key, column_index, original_name, "
				+ "inferred_type, unit, format_string, format_available, sample_values, created_at) VALUES "
				+ "(?, 'c1', 0, '商品', 'TEXT', NULL, NULL, FALSE, '螺丝', CURRENT_TIMESTAMP)", readyId);

		MybatisConfiguration configuration = new MybatisConfiguration();
		configuration.setMapUnderscoreToCamelCase(true);
		configuration.addMapper(ExcelSheetMapper.class);
		configuration.addMapper(ExcelColumnMapper.class);
		MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
		factoryBean.setDataSource(dataSource);
		factoryBean.setConfiguration(configuration);
		factoryBean.afterPropertiesSet();
		SqlSessionFactory factory = factoryBean.getObject();

		catalog = new MyBatisTabularCatalog(new SqlSessionTemplate(factory).getMapper(ExcelSheetMapper.class),
				new SqlSessionTemplate(factory).getMapper(ExcelColumnMapper.class));
	}

	@Test
	void excludesReadySheetsOfDeletedDocuments() {
		jdbcTemplate.update("INSERT INTO document (id, deleted_at) VALUES (12, CURRENT_TIMESTAMP)");
		jdbcTemplate.update("INSERT INTO excel_sheet (document_id, sheet_index, sheet_name, table_name, status, "
				+ "row_count, column_count, header_row_no, evidence, created_at) VALUES "
				+ "(12, 0, '已删', 'x12s0', 'READY', 1, 1, 1, 'ok', CURRENT_TIMESTAMP)");
		Long deletedSheetId = jdbcTemplate.queryForObject(
				"SELECT id FROM excel_sheet WHERE document_id = 12", Long.class);
		jdbcTemplate.update("INSERT INTO excel_column (sheet_id, column_key, column_index, original_name, "
				+ "inferred_type, unit, format_string, format_available, sample_values, created_at) VALUES "
				+ "(?, 'c1', 0, '商品', 'TEXT', NULL, NULL, FALSE, '螺丝', CURRENT_TIMESTAMP)", deletedSheetId);

		List<TabularTable> tables = catalog.readyTables();

		assertEquals(1, tables.size());
		assertEquals(10L, tables.get(0).documentId());
	}

	@Test
	void returnsOnlyReadySheetsWithColumnsOrdered() {
		List<TabularTable> tables = catalog.readyTables();

		assertEquals(1, tables.size());
		TabularTable table = tables.get(0);
		assertEquals(10L, table.documentId());
		assertEquals(1, table.sheetIndex());
		assertEquals("库存", table.sheetName());
		assertEquals("x10s1", table.tableName());
		assertEquals(5, table.rowCount());
		assertEquals(2, table.columns().size());
		assertEquals("c1", table.columns().get(0).columnKey());
		assertEquals("商品", table.columns().get(0).originalName());
		assertEquals(InferredType.TEXT, table.columns().get(0).inferredType());
		assertTrue(!table.columns().get(0).formatAvailable());
		assertEquals("c2", table.columns().get(1).columnKey());
		assertEquals("金额", table.columns().get(1).originalName());
		assertEquals(InferredType.NUMBER, table.columns().get(1).inferredType());
		assertEquals("万元", table.columns().get(1).unit());
		assertEquals("#,##0.00", table.columns().get(1).formatString());
		assertTrue(table.columns().get(1).formatAvailable());
	}

}
