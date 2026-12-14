package cn.gzhu.know.excel;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MybatisSheetTableGatewayTest {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private JdbcTemplate jdbcTemplate;

	private MybatisSheetTableGateway gateway;

	@BeforeEach
	void setUp() throws Exception {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:tabular" + SEQUENCE.incrementAndGet() + ";DB_CLOSE_DELAY=-1", "sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("CREATE SCHEMA IF NOT EXISTS " + SheetTables.SCHEMA);

		MybatisConfiguration configuration = new MybatisConfiguration();
		configuration.addMapper(SheetTableMapper.class);
		MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
		factoryBean.setDataSource(dataSource);
		factoryBean.setConfiguration(configuration);
		factoryBean.afterPropertiesSet();
		SqlSessionFactory factory = factoryBean.getObject();

		gateway = new MybatisSheetTableGateway(new SqlSessionTemplate(factory).getMapper(SheetTableMapper.class));
	}

	@Test
	void createsTableAndWritesDisplayText() {
		gateway.create("x1s0", 3);
		gateway.insert("x1s0", 3, List.of(new Object[] { 1, "华东", "12.50%", null },
				new Object[] { 2, "华南", "1,234.00", "2024/1/5" }));

		List<Map<String, Object>> rows = jdbcTemplate
			.queryForList("SELECT row_no, c1, c2, c3 FROM know_tabular.x1s0 ORDER BY row_no");

		assertEquals(2, rows.size());
		assertEquals(1, rows.get(0).get("row_no"));
		assertEquals("华东", rows.get(0).get("c1"));
		assertEquals("12.50%", rows.get(0).get("c2"));
		assertNull(rows.get(0).get("c3"));
		assertEquals("2024/1/5", rows.get(1).get("c3"));
	}

	@Test
	void dropIsIdempotentAndAllowsRecreate() {
		gateway.drop("x2s0");
		gateway.create("x2s0", 1);
		gateway.drop("x2s0");
		gateway.drop("x2s0");

		gateway.create("x2s0", 1);
		gateway.insert("x2s0", 1, List.<Object[]>of(new Object[] { 1, "a" }));

		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM know_tabular.x2s0", Integer.class));
	}

	@Test
	void writesFullWidthTable() {
		gateway.create("x3s0", 40);
		Object[] row = new Object[41];
		row[0] = 1;
		for (int index = 1; index <= 40; index++) {
			row[index] = "v" + index;
		}
		gateway.insert("x3s0", 40, List.<Object[]>of(row));

		assertEquals("v40", jdbcTemplate.queryForObject("SELECT c40 FROM know_tabular.x3s0", String.class));
	}

	@Test
	void rejectsTableNameOutsideGeneratedShape() {
		assertThrows(IllegalArgumentException.class, () -> gateway.drop("x1s0; DROP TABLE document"));
		assertThrows(IllegalArgumentException.class, () -> gateway.create("document", 1));
	}

}
