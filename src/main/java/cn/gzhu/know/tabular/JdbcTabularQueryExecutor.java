package cn.gzhu.know.tabular;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import cn.gzhu.know.excel.SheetTableGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 使用独立只读数据源执行受控 SELECT：每次查询包一层 LIMIT 200，MySQL 会话设
 * {@code max_execution_time=3000}，JDBC 语句再设 3 秒超时。
 */
public class JdbcTabularQueryExecutor implements TabularQueryExecutor, AutoCloseable {

	private static final Logger log = LoggerFactory.getLogger(JdbcTabularQueryExecutor.class);

	static final long MAX_EXECUTION_TIME_MS = 3000;

	private static final Pattern COLUMN_KEY = Pattern.compile("c\\d+");

	private static final String SAMPLES_BY_ROW_NO = " ORDER BY row_no LIMIT ";

	private final JdbcTemplate jdbcTemplate;

	private final AutoCloseable closeable;

	public JdbcTabularQueryExecutor(JdbcTemplate jdbcTemplate) {
		this(jdbcTemplate, null);
	}

	public JdbcTabularQueryExecutor(JdbcTemplate jdbcTemplate, AutoCloseable closeable) {
		this.jdbcTemplate = jdbcTemplate;
		this.closeable = closeable;
	}

	@Override
	public QueryResult execute(String sql) {
		String wrapped = "SELECT * FROM (" + stripTrailingSemicolon(sql) + ") AS _q LIMIT " + MAX_RESULT_ROWS;
		return jdbcTemplate.execute((ConnectionCallback<QueryResult>) connection -> {
			applySessionLimits(connection);
			try (PreparedStatement statement = connection.prepareStatement(wrapped)) {
				statement.setQueryTimeout(3);
				try (ResultSet resultSet = statement.executeQuery()) {
					return readResult(resultSet);
				}
			}
		});
	}

	@Override
	public List<List<String>> sampleRows(String tableName, List<String> columnKeys, int limit) {
		requireTableName(tableName);
		if (columnKeys == null || columnKeys.isEmpty()) {
			return List.of();
		}
		for (String columnKey : columnKeys) {
			if (columnKey == null || !COLUMN_KEY.matcher(columnKey).matches()) {
				throw new IllegalArgumentException("非法列键");
			}
		}
		int boundedLimit = Math.max(1, Math.min(limit, TabularPromptBuilder.SAMPLE_ROWS));
		String sql = "SELECT " + String.join(", ", columnKeys) + " FROM " + TabularSqlValidator.TABULAR_SCHEMA + "."
				+ tableName + SAMPLES_BY_ROW_NO + boundedLimit;
		return jdbcTemplate.execute((ConnectionCallback<List<List<String>>>) connection -> {
			applySessionLimits(connection);
			try (PreparedStatement statement = connection.prepareStatement(sql)) {
				statement.setQueryTimeout(3);
				try (ResultSet resultSet = statement.executeQuery()) {
					List<List<String>> rows = new ArrayList<>();
					int columnCount = resultSet.getMetaData().getColumnCount();
					while (resultSet.next()) {
						List<String> row = new ArrayList<>(columnCount);
						for (int index = 1; index <= columnCount; index++) {
							Object value = resultSet.getObject(index);
							row.add(value == null ? null : String.valueOf(value));
						}
						rows.add(row);
					}
					return rows;
				}
			}
		});
	}

	private QueryResult readResult(ResultSet resultSet) throws SQLException {
		ResultSetMetaData metaData = resultSet.getMetaData();
		int columnCount = metaData.getColumnCount();
		List<String> columns = new ArrayList<>(columnCount);
		for (int index = 1; index <= columnCount; index++) {
			columns.add(metaData.getColumnLabel(index));
		}
		List<List<Object>> rows = new ArrayList<>();
		while (resultSet.next()) {
			List<Object> row = new ArrayList<>(columnCount);
			for (int index = 1; index <= columnCount; index++) {
				row.add(normalizeValue(resultSet.getObject(index)));
			}
			rows.add(row);
		}
		return new QueryResult(columns, rows, rows.size() >= MAX_RESULT_ROWS);
	}

	private Object normalizeValue(Object value) {
		if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
			return value;
		}
		if (value instanceof byte[] bytes) {
			return new String(bytes, StandardCharsets.UTF_8);
		}
		return String.valueOf(value);
	}

	private void applySessionLimits(Connection connection) throws SQLException {
		String product = connection.getMetaData().getDatabaseProductName();
		if (product != null && product.toLowerCase(Locale.ROOT).contains("mysql")) {
			try (Statement statement = connection.createStatement()) {
				statement.execute("SET SESSION max_execution_time = " + MAX_EXECUTION_TIME_MS);
			}
		}
	}

	private void requireTableName(String tableName) {
		if (tableName == null || !SheetTableGateway.TABLE_NAME.matcher(tableName).matches()) {
			throw new IllegalArgumentException("非法表名");
		}
	}

	private String stripTrailingSemicolon(String sql) {
		String cleaned = sql == null ? "" : sql.trim();
		while (cleaned.endsWith(";")) {
			cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
		}
		return cleaned;
	}

	@Override
	public void close() {
		if (closeable == null) {
			return;
		}
		try {
			closeable.close();
		}
		catch (Exception ex) {
			log.warn("表格只读数据源关闭失败: error={}", ex.getClass().getSimpleName());
		}
	}

}
