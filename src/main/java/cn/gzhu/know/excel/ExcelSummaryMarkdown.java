package cn.gzhu.know.excel;

import java.util.List;

import org.springframework.stereotype.Component;

/**
 * 把一份 Excel 的结构化结果渲染成表结构摘要 Markdown：每张工作表一节，供分块与向量存储做目录定位。
 *
 * <p>
 * 成功的工作表列出物理表名、列清单与前 5 行样例；失败的工作表只写原因码一行，不把脏数据带进摘要。
 */
@Component
public class ExcelSummaryMarkdown {

	static final int SAMPLE_ROWS = 5;

	public String render(ExcelIngestionResult result) {
		StringBuilder markdown = new StringBuilder();
		for (SheetRecord sheet : result.sheets()) {
			if (markdown.length() > 0) {
				markdown.append("\n\n");
			}
			markdown.append("## 工作表：").append(singleLine(sheet.sheetName())).append("\n\n");
			if (!sheet.ready()) {
				markdown.append("该工作表未能结构化：").append(failureCode(sheet));
				continue;
			}
			appendReadySection(markdown, sheet);
		}
		return markdown.toString();
	}

	private void appendReadySection(StringBuilder markdown, SheetRecord sheet) {
		markdown.append("物理表名：`").append(sheet.tableName()).append("`\n\n");
		markdown.append("| 列键 | 原名 | 类型 | 单位 | 格式 |\n");
		markdown.append("| --- | --- | --- | --- | --- |\n");
		for (ColumnMeta column : sheet.columns()) {
			markdown.append("| ").append(cell(column.columnKey()))
				.append(" | ").append(cell(column.originalName()))
				.append(" | ").append(column.inferredType().name())
				.append(" | ").append(cell(column.unit()))
				.append(" | ").append(cell(formatOf(column))).append(" |\n");
		}
		List<List<String>> samples = sheet.sampleRows().stream().limit(SAMPLE_ROWS).toList();
		if (samples.isEmpty()) {
			markdown.append("\n样例：无");
			return;
		}
		markdown.append("\n前 ").append(samples.size()).append(" 行样例：\n\n");
		markdown.append("|");
		for (ColumnMeta column : sheet.columns()) {
			markdown.append(" ").append(cell(column.columnKey())).append(" |");
		}
		markdown.append("\n|");
		for (int index = 0; index < sheet.columns().size(); index++) {
			markdown.append(" --- |");
		}
		for (List<String> row : samples) {
			markdown.append("\n|");
			for (int index = 0; index < sheet.columns().size(); index++) {
				markdown.append(" ").append(cell(index < row.size() ? row.get(index) : null)).append(" |");
			}
		}
	}

	private String formatOf(ColumnMeta column) {
		return column.formatAvailable() ? column.formatString() : "不可用";
	}

	private String failureCode(SheetRecord sheet) {
		String evidence = sheet.evidence();
		if (evidence == null || evidence.isBlank()) {
			return SheetFailureReason.INSTALL_FAILED.name();
		}
		int colon = evidence.indexOf(':');
		return (colon >= 0 ? evidence.substring(0, colon) : evidence).trim();
	}

	private String cell(String value) {
		return value == null ? "" : singleLine(value).replace("|", "\\|");
	}

	private String singleLine(String value) {
		if (value == null) {
			return "";
		}
		return value.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ');
	}

}
