package cn.gzhu.know.tabular;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 受控 Text-to-SQL 问答编排：选候选表 → 生成 SQL → AST 校验 → 只读执行 → 结果呈现。
 *
 * <p>
 * SQL 执行异常与 0 行都不重试、不改写 SQL，直接返回"未查询到匹配数据"并回传 sql 供人工核对；
 * 超过 50 行时不调用模型生成说明，只返回表格与行数说明。
 */
@Service
public class TabularQueryService {

	private static final Logger log = LoggerFactory.getLogger(TabularQueryService.class);

	static final String NO_TABLE_ANSWER = "未找到可回答该问题的表格";

	static final String NO_DATA_ANSWER = "未查询到匹配数据";

	static final int MODEL_SUMMARY_ROW_LIMIT = 50;

	private final TabularCatalog catalog;

	private final TabularSqlAssistant sqlAssistant;

	private final TabularAnswerAssistant answerAssistant;

	private final TabularQueryExecutor executor;

	public TabularQueryService(TabularCatalog catalog, TabularSqlAssistant sqlAssistant,
			TabularAnswerAssistant answerAssistant, TabularQueryExecutor executor) {
		this.catalog = catalog;
		this.sqlAssistant = sqlAssistant;
		this.answerAssistant = answerAssistant;
		this.executor = executor;
	}

	public TabularQueryResponse query(String question) {
		List<TabularTable> tables = TabularTableSelector.select(catalog.readyTables(), question);
		if (tables.isEmpty()) {
			log.info("表格问答未命中候选表: tables=0");
			return new TabularQueryResponse(NO_TABLE_ANSWER, null, List.of(), List.of(), 0, false, List.of());
		}
		List<String> tableNames = tables.stream().map(TabularTable::tableName).toList();
		List<TabularPromptBuilder.TablePrompt> promptTables = new ArrayList<>(tables.size());
		for (TabularTable table : tables) {
			promptTables.add(new TabularPromptBuilder.TablePrompt(table, samples(table, tables.size())));
		}
		String rawSql = sqlAssistant.generateSql(TabularPromptBuilder.sqlPrompt(question, promptTables));
		TabularSqlValidator.ValidationResult validation = TabularSqlValidator.validate(rawSql,
				Set.copyOf(tableNames));
		if (!validation.valid()) {
			log.warn("表格问答 SQL 校验未通过: valid=false, tables={}, reason={}", tables.size(),
					validation.reason());
			return noData(validation.sql(), tableNames);
		}
		log.info("表格问答 SQL 校验通过: valid=true, tables={}", tables.size());

		QueryResult result;
		try {
			result = executor.execute(validation.sql());
		}
		catch (RuntimeException ex) {
			log.warn("表格问答查询执行失败: tables={}, error={}", tables.size(), ex.getClass().getSimpleName());
			return noData(validation.sql(), tableNames);
		}
		if (result.rows().isEmpty()) {
			return new TabularQueryResponse(NO_DATA_ANSWER, validation.sql(), result.columns(), List.of(), 0,
					false, tableNames);
		}
		return new TabularQueryResponse(answer(question, validation.sql(), result), validation.sql(),
				result.columns(), result.rows(), result.rowCount(), result.truncated(), tableNames);
	}

	private List<List<String>> samples(TabularTable table, int candidateCount) {
		if (table.columns().isEmpty()) {
			return List.of();
		}
		List<String> columnKeys = table.columns().stream().map(TabularColumn::columnKey).toList();
		try {
			return executor.sampleRows(table.tableName(), columnKeys, TabularPromptBuilder.SAMPLE_ROWS);
		}
		catch (RuntimeException ex) {
			log.warn("表格问答样例读取失败: tables={}, error={}", candidateCount, ex.getClass().getSimpleName());
			return List.of();
		}
	}

	private String answer(String question, String sql, QueryResult result) {
		if (result.rowCount() > MODEL_SUMMARY_ROW_LIMIT) {
			return result.truncated()
					? "共 " + result.rowCount() + " 行，已展示前 " + TabularQueryExecutor.MAX_RESULT_ROWS + " 行"
					: "共 " + result.rowCount() + " 行";
		}
		return answerAssistant
			.explain(TabularPromptBuilder.explanationPrompt(question, sql, result.columns(), result.rows()));
	}

	private TabularQueryResponse noData(String sql, List<String> tableNames) {
		return new TabularQueryResponse(NO_DATA_ANSWER, sql, List.of(), List.of(), 0, false, tableNames);
	}

}
