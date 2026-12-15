package cn.gzhu.know.tabular;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 按问题与表名 / 列原名的字面重叠挑候选表，最多 5 张，重叠度高的在前。
 *
 * <p>
 * 中文没有空格分词，这里用规范化后的字符二元组（bigram）做字面重叠：列名"销售额（万元）"
 * 与问题中的"销售额"共享"销售""售额"两个二元组，因此能被命中。
 */
public final class TabularTableSelector {

	static final int MAX_CANDIDATES = 5;

	private TabularTableSelector() {
	}

	public static List<TabularTable> select(List<TabularTable> tables, String question) {
		if (tables == null || tables.isEmpty() || question == null || question.isBlank()) {
			return List.of();
		}
		String normalizedQuestion = normalize(question);
		if (normalizedQuestion.isEmpty()) {
			return List.of();
		}
		return tables.stream()
			.map(table -> new ScoredTable(table, score(table, normalizedQuestion)))
			.filter(scored -> scored.score() > 0)
			.sorted(Comparator.comparingInt(ScoredTable::score)
				.reversed()
				.thenComparing(scored -> scored.table().tableName()))
			.limit(MAX_CANDIDATES)
			.map(ScoredTable::table)
			.toList();
	}

	private static int score(TabularTable table, String normalizedQuestion) {
		int score = overlap(table.tableName(), normalizedQuestion);
		for (TabularColumn column : table.columns()) {
			score += overlap(column.originalName(), normalizedQuestion);
		}
		return score;
	}

	private static int overlap(String name, String normalizedQuestion) {
		if (name == null || name.isBlank()) {
			return 0;
		}
		String normalizedName = normalize(name);
		int length = normalizedName.codePointCount(0, normalizedName.length());
		if (length == 0) {
			return 0;
		}
		if (length == 1) {
			return normalizedQuestion.contains(normalizedName) ? 1 : 0;
		}
		int[] codePoints = normalizedName.codePoints().toArray();
		Set<String> bigrams = new HashSet<>();
		for (int index = 0; index + 1 < codePoints.length; index++) {
			bigrams.add(new String(codePoints, index, 2));
		}
		int matched = 0;
		for (String bigram : bigrams) {
			if (normalizedQuestion.contains(bigram)) {
				matched++;
			}
		}
		return matched;
	}

	private static String normalize(String value) {
		return value.codePoints()
			.filter(Character::isLetterOrDigit)
			.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
			.toString()
			.toLowerCase(Locale.ROOT);
	}

	private record ScoredTable(TabularTable table, int score) {
	}

}
