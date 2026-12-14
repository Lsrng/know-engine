package cn.gzhu.know.excel;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 表头判定与列类型推断，纯函数：输入前 100 行采样，输出可建表计划或拒收原因，不碰存储与数据库。
 *
 * <p>
 * 规则见 {@code .scratch/excel-ingestion/spec.md}：候选表头行是前 10 行里第一个非空单元格 ≥ 2 的行；
 * 该行非空列需覆盖其下数据列 ≥ 80%；其下前 50 行里每列同类型占比需 ≥ 95%；
 * 表头单元格不得全部能解析成数字或日期。
 */
public final class SheetHeaderDetector {

	static final int HEADER_SCAN_ROWS = 10;

	static final int TYPE_SAMPLE_ROWS = 50;

	static final int SAMPLE_VALUE_COUNT = 3;

	static final double MIN_COVERAGE = 0.8;

	static final double MIN_TYPE_RATIO = 0.95;

	static final int DATE_SERIAL_MIN = 20000;

	static final int DATE_SERIAL_MAX = 60000;

	private static final Pattern UNIT = Pattern.compile("[（(]([^（）()]{1,32})[）)]\\s*$");

	private static final Pattern RATE_NAME = Pattern.compile("率|比|占比|百分比|折扣|涨幅");

	private SheetHeaderDetector() {
	}

	public static SheetAnalysis detect(List<SampleRow> sample, int maxColumns) {
		int columnCount = columnCount(sample);
		if (columnCount == 0) {
			return rejected(SheetFailureReason.EMPTY_SHEET, 0, "前 100 行没有非空单元格");
		}
		if (columnCount > maxColumns) {
			return rejected(SheetFailureReason.TOO_MANY_COLUMNS, columnCount,
					columnCount + " 列超过上限 " + maxColumns);
		}
		SampleRow header = headerRow(sample);
		if (header == null) {
			return rejected(SheetFailureReason.HEADER_NOT_FOUND, columnCount, "前 10 行没有非空单元格 ≥ 2 的行");
		}
		if (allNumericOrDate(header)) {
			return rejected(SheetFailureReason.HEADER_NOT_FOUND, columnCount,
					"第 " + header.rowNo() + " 行全部可解析为数字或日期，不视为表头");
		}
		List<SampleRow> below = rowsBelow(sample, header, TYPE_SAMPLE_ROWS);
		if (below.isEmpty()) {
			return rejected(SheetFailureReason.EMPTY_SHEET, columnCount, "表头下没有记录行");
		}
		double coverage = coverage(header, below);
		if (coverage < MIN_COVERAGE) {
			return rejected(SheetFailureReason.HEADER_NOT_FOUND, columnCount,
					"第 " + header.rowNo() + " 行非空列覆盖数据列 " + percent(coverage) + "，低于 80%");
		}

		List<ColumnStats> stats = tally(below, columnCount);
		for (int index = 0; index < columnCount; index++) {
			ColumnStats column = stats.get(index);
			if (column.total() > 0 && column.dominantRatio() < MIN_TYPE_RATIO) {
				return rejected(SheetFailureReason.COLUMN_TYPE_INCONSISTENT, columnCount,
						"c" + (index + 1) + " 同类型占比 " + percent(column.dominantRatio()) + "，低于 95%");
			}
		}

		List<ColumnMeta> columns = columns(header, stats);
		for (int index = 0; index < columnCount; index++) {
			ColumnStats column = stats.get(index);
			if (!column.formatMissing) {
				continue;
			}
			String name = columns.get(index).originalName();
			if (name != null && RATE_NAME.matcher(name).find()) {
				return rejected(SheetFailureReason.FORMAT_UNKNOWN, columnCount,
						"c" + (index + 1) + " " + name + " 格式不可判定，百分比可能已退化为小数");
			}
			if (column.allIntegersWithinDateSerialRange()) {
				return rejected(SheetFailureReason.FORMAT_UNKNOWN, columnCount,
						"c" + (index + 1) + " 整列是 " + DATE_SERIAL_MIN + "-" + DATE_SERIAL_MAX
								+ " 的整数，疑似日期序列号");
			}
		}

		String evidence = "表头行 " + header.rowNo() + "，列 " + columnCount + "，覆盖 " + percent(coverage);
		return new SheetAnalysis(columnCount, header.rowNo(), columns, null, evidence);
	}

	private static int columnCount(List<SampleRow> sample) {
		int max = -1;
		for (SampleRow row : sample) {
			for (Map.Entry<Integer, SheetCell> entry : row.cells().entrySet()) {
				if (entry.getValue().present()) {
					max = Math.max(max, entry.getKey());
				}
			}
		}
		return max + 1;
	}

	private static SampleRow headerRow(List<SampleRow> sample) {
		int limit = Math.min(HEADER_SCAN_ROWS, sample.size());
		for (SampleRow row : sample.subList(0, limit)) {
			if (presentCount(row) >= 2) {
				return row;
			}
		}
		return null;
	}

	private static int presentCount(SampleRow row) {
		int count = 0;
		for (SheetCell cell : row.cells().values()) {
			if (cell.present()) {
				count++;
			}
		}
		return count;
	}

	private static boolean allNumericOrDate(SampleRow row) {
		boolean any = false;
		for (SheetCell cell : row.cells().values()) {
			if (!cell.present()) {
				continue;
			}
			if (cell.kind() != CellKind.NUMBER && cell.kind() != CellKind.DATE) {
				return false;
			}
			any = true;
		}
		return any;
	}

	private static List<SampleRow> rowsBelow(List<SampleRow> sample, SampleRow header, int limit) {
		List<SampleRow> below = new ArrayList<>(limit);
		boolean after = false;
		for (SampleRow row : sample) {
			if (!after) {
				after = row.rowNo() == header.rowNo();
				continue;
			}
			if (below.size() == limit) {
				break;
			}
			below.add(row);
		}
		return below;
	}

	private static double coverage(SampleRow header, List<SampleRow> below) {
		Set<Integer> dataColumns = new LinkedHashSet<>();
		for (SampleRow row : below) {
			for (Map.Entry<Integer, SheetCell> entry : row.cells().entrySet()) {
				if (entry.getValue().present()) {
					dataColumns.add(entry.getKey());
				}
			}
		}
		if (dataColumns.isEmpty()) {
			return 0;
		}
		long covered = dataColumns.stream().filter(header::present).count();
		return (double) covered / dataColumns.size();
	}

	private static List<ColumnStats> tally(List<SampleRow> below, int columnCount) {
		List<ColumnStats> stats = new ArrayList<>(columnCount);
		for (int index = 0; index < columnCount; index++) {
			stats.add(new ColumnStats());
		}
		for (SampleRow row : below) {
			for (int index = 0; index < columnCount; index++) {
				stats.get(index).accept(row.cell(index));
			}
		}
		return stats;
	}

	private static List<ColumnMeta> columns(SampleRow header, List<ColumnStats> stats) {
		List<ColumnMeta> columns = new ArrayList<>(stats.size());
		Map<String, Integer> seen = new HashMap<>();
		for (int index = 0; index < stats.size(); index++) {
			String name = headerName(header, index);
			String unit = unitOf(name);
			ColumnStats column = stats.get(index);
			columns.add(new ColumnMeta("c" + (index + 1), index, unique(name, seen),
					InferredType.of(column.dominantKind()), unit, column.formatString, !column.formatMissing,
					column.samples));
		}
		return columns;
	}

	private static String headerName(SampleRow header, int index) {
		SheetCell cell = header.cell(index);
		if (!cell.present() || cell.displayText() == null) {
			return null;
		}
		String name = cell.displayText().trim();
		return name.isEmpty() ? null : name;
	}

	private static String unitOf(String name) {
		if (name == null) {
			return null;
		}
		Matcher matcher = UNIT.matcher(name);
		if (!matcher.find()) {
			return null;
		}
		String unit = matcher.group(1).trim();
		return unit.isEmpty() ? null : unit;
	}

	private static String unique(String name, Map<String, Integer> seen) {
		if (name == null) {
			return null;
		}
		int count = seen.merge(name, 1, Integer::sum);
		return count == 1 ? name : name + "_" + count;
	}

	private static SheetAnalysis rejected(SheetFailureReason reason, int columnCount, String detail) {
		return new SheetAnalysis(columnCount, null, List.of(), reason, detail);
	}

	private static String percent(double ratio) {
		return Math.round(ratio * 100) + "%";
	}

	/**
	 * 单列的采样统计：类型计数、格式可用性、格式串与样例值。
	 */
	private static final class ColumnStats {

		private int number;

		private int date;

		private int text;

		private boolean formatMissing;

		private boolean allInDateSerialRange = true;

		private String formatString;

		private final List<String> samples = new ArrayList<>(SAMPLE_VALUE_COUNT);

		private void accept(SheetCell cell) {
			if (!cell.present()) {
				return;
			}
			switch (cell.kind()) {
				case NUMBER -> number++;
				case DATE -> date++;
				default -> text++;
			}
			if ((cell.kind() == CellKind.NUMBER || cell.kind() == CellKind.DATE) && !cell.formatAvailable()) {
				formatMissing = true;
			}
			if (!isDateSerial(cell.number())) {
				allInDateSerialRange = false;
			}
			if (formatString == null && cell.formatString() != null) {
				formatString = cell.formatString();
			}
			if (samples.size() < SAMPLE_VALUE_COUNT && cell.displayText() != null) {
				samples.add(cell.displayText());
			}
		}

		private static boolean isDateSerial(BigDecimal value) {
			if (value == null || value.stripTrailingZeros().scale() > 0) {
				return false;
			}
			return value.compareTo(BigDecimal.valueOf(DATE_SERIAL_MIN)) >= 0
					&& value.compareTo(BigDecimal.valueOf(DATE_SERIAL_MAX)) <= 0;
		}

		private int total() {
			return number + date + text;
		}

		private int dominantCount() {
			return Math.max(number, Math.max(date, text));
		}

		private double dominantRatio() {
			return total() == 0 ? 1 : (double) dominantCount() / total();
		}

		private CellKind dominantKind() {
			if (total() == 0) {
				return CellKind.TEXT;
			}
			int dominant = dominantCount();
			if (number == dominant) {
				return CellKind.NUMBER;
			}
			return date == dominant ? CellKind.DATE : CellKind.TEXT;
		}

		private boolean allIntegersWithinDateSerialRange() {
			return number > 0 && date == 0 && text == 0 && allInDateSerialRange;
		}

	}

}
