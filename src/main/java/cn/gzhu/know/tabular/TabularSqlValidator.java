package cn.gzhu.know.tabular;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.util.TablesNamesFinder;

/**
 * 受控 Text-to-SQL 的 AST 校验：模型生成的 SQL 必须能解析、只有一条 SELECT、所有表名命中候选表白名单，
 * 且不能访问系统库或写文件。
 */
public final class TabularSqlValidator {

	public static final String TABULAR_SCHEMA = "know_tabular";

	static final String REASON_EMPTY = "EMPTY_SQL";

	static final String REASON_MULTIPLE = "MULTIPLE_STATEMENTS";

	static final String REASON_UNPARSEABLE = "UNPARSEABLE";

	static final String REASON_NOT_SELECT = "NOT_SELECT";

	static final String REASON_SYSTEM_SCHEMA = "SYSTEM_SCHEMA";

	static final String REASON_TABLE_NOT_ALLOWED = "TABLE_NOT_ALLOWED";

	static final String REASON_INTO_OUTFILE = "INTO_OUTFILE";

	private static final Pattern INTO_OUTFILE = Pattern.compile("\\bINTO\\s+(OUTFILE|DUMPFILE)\\b",
			Pattern.CASE_INSENSITIVE);

	private static final Set<String> SYSTEM_SCHEMAS = Set.of("mysql", "information_schema", "performance_schema",
			"sys");

	private TabularSqlValidator() {
	}

	public static ValidationResult validate(String sql, Set<String> allowedTables) {
		String cleaned = clean(sql);
		if (cleaned.isEmpty()) {
			return ValidationResult.invalid(cleaned, REASON_EMPTY);
		}
		if (INTO_OUTFILE.matcher(cleaned).find()) {
			return ValidationResult.invalid(cleaned, REASON_INTO_OUTFILE);
		}
		Statements statements;
		try {
			statements = CCJSqlParserUtil.parseStatements(cleaned);
		}
		catch (JSQLParserException | RuntimeException ex) {
			return ValidationResult.invalid(cleaned, REASON_UNPARSEABLE);
		}
		if (statements == null || statements.size() == 0) {
			return ValidationResult.invalid(cleaned, REASON_EMPTY);
		}
		if (statements.size() != 1) {
			return ValidationResult.invalid(cleaned, REASON_MULTIPLE);
		}
		Statement statement = statements.get(0);
		if (!(statement instanceof Select)) {
			return ValidationResult.invalid(cleaned, REASON_NOT_SELECT);
		}
		for (String rawTable : findTables(statement)) {
			String rejection = checkTable(rawTable, allowedTables);
			if (rejection != null) {
				return ValidationResult.invalid(cleaned, rejection);
			}
		}
		return ValidationResult.valid(cleaned);
	}

	private static Set<String> findTables(Statement statement) {
		try {
			@SuppressWarnings("rawtypes")
			TablesNamesFinder finder = new TablesNamesFinder();
			return finder.getTables(statement);
		}
		catch (RuntimeException ex) {
			// 表名提取失败按不可解析处理，交由调用方走"未查询到匹配数据"。
			return Set.of("__UNPARSEABLE__");
		}
	}

	private static String checkTable(String rawTable, Set<String> allowedTables) {
		if (rawTable == null || rawTable.isBlank()) {
			return REASON_TABLE_NOT_ALLOWED;
		}
		String raw = rawTable.trim();
		int dot = raw.lastIndexOf('.');
		String schema = dot >= 0 ? unquote(raw.substring(0, dot)) : null;
		String name = unquote(dot >= 0 ? raw.substring(dot + 1) : raw);
		if (schema != null && !schema.isEmpty()) {
			String normalizedSchema = schema.toLowerCase(Locale.ROOT);
			if (SYSTEM_SCHEMAS.contains(normalizedSchema)) {
				return REASON_SYSTEM_SCHEMA;
			}
			if (!TABULAR_SCHEMA.equals(normalizedSchema)) {
				return REASON_TABLE_NOT_ALLOWED;
			}
		}
		if (allowedTables == null || !allowedTables.contains(name)) {
			return REASON_TABLE_NOT_ALLOWED;
		}
		return null;
	}

	private static String unquote(String value) {
		String trimmed = value.trim();
		if (trimmed.length() >= 2) {
			char first = trimmed.charAt(0);
			char last = trimmed.charAt(trimmed.length() - 1);
			if ((first == '`' && last == '`') || (first == '"' && last == '"') || (first == '[' && last == ']')) {
				return trimmed.substring(1, trimmed.length() - 1);
			}
		}
		return trimmed;
	}

	private static String clean(String sql) {
		if (sql == null) {
			return "";
		}
		String cleaned = sql.trim();
		if (cleaned.startsWith("```")) {
			int firstLineEnd = cleaned.indexOf('\n');
			if (firstLineEnd >= 0) {
				cleaned = cleaned.substring(firstLineEnd + 1);
			}
			if (cleaned.endsWith("```")) {
				cleaned = cleaned.substring(0, cleaned.length() - 3);
			}
			cleaned = cleaned.trim();
		}
		while (cleaned.endsWith(";")) {
			cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
		}
		return cleaned;
	}

	public record ValidationResult(boolean valid, String sql, String reason) {

		static ValidationResult valid(String sql) {
			return new ValidationResult(true, sql, null);
		}

		static ValidationResult invalid(String sql, String reason) {
			return new ValidationResult(false, sql, reason);
		}

	}

}
