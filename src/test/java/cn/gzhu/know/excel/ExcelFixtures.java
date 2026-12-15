package cn.gzhu.know.excel;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.fesod.sheet.ExcelWriter;
import org.apache.fesod.sheet.FesodSheet;
import org.apache.fesod.sheet.metadata.data.DataFormatData;
import org.apache.fesod.sheet.metadata.data.FormulaData;
import org.apache.fesod.sheet.metadata.data.WriteCellData;
import org.apache.fesod.sheet.support.ExcelTypeEnum;
import org.apache.fesod.sheet.write.handler.SheetWriteHandler;
import org.apache.fesod.sheet.write.handler.context.SheetWriteHandlerContext;

/**
 * 测试样本现场生成：不提交二进制夹具，格式（百分比、千分位、日期、公式缓存值）由 Fesod 写入。
 */
public final class ExcelFixtures {

	private ExcelFixtures() {
	}

	public static byte[] xlsx(SheetSpec... sheets) {
		return write(ExcelTypeEnum.XLSX, sheets);
	}

	public static byte[] xls(SheetSpec... sheets) {
		return write(ExcelTypeEnum.XLS, sheets);
	}

	public static SheetSpec sheet(int index, String name, List<WriteCellData<?>>... rows) {
		return new SheetSpec(index, name, false, List.of(rows));
	}

	static SheetSpec hiddenSheet(int index, String name, List<WriteCellData<?>>... rows) {
		return new SheetSpec(index, name, true, List.of(rows));
	}

	public static List<WriteCellData<?>> row(WriteCellData<?>... cells) {
		return List.of(cells);
	}

	public static WriteCellData<?> text(String value) {
		return new WriteCellData<>(value);
	}

	public static WriteCellData<?> number(String value) {
		return new WriteCellData<>(new BigDecimal(value));
	}

	public static WriteCellData<?> percent(String value) {
		return styled(value, "0.00%");
	}

	public static WriteCellData<?> thousands(String value) {
		return styled(value, "#,##0.00");
	}

	static WriteCellData<?> date(int year, int month, int day) {
		WriteCellData<?> cell = new WriteCellData<>(LocalDateTime.of(year, month, day, 0, 0));
		cell.getOrCreateStyle().setDataFormatData(format("yyyy/m/d"));
		return cell;
	}

	static WriteCellData<?> formula(String formula, String cached) {
		WriteCellData<?> cell = new WriteCellData<>(new BigDecimal(cached));
		FormulaData data = new FormulaData();
		data.setFormulaValue(formula);
		cell.setFormulaData(data);
		return cell;
	}

	private static WriteCellData<?> styled(String value, String pattern) {
		WriteCellData<?> cell = new WriteCellData<>(new BigDecimal(value));
		cell.getOrCreateStyle().setDataFormatData(format(pattern));
		return cell;
	}

	private static DataFormatData format(String pattern) {
		DataFormatData format = new DataFormatData();
		format.setFormat(pattern);
		return format;
	}

	private static byte[] write(ExcelTypeEnum type, SheetSpec... sheets) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ExcelWriter writer = FesodSheet.write(out).excelType(type).build();
		for (SheetSpec spec : sheets) {
			var builder = FesodSheet.writerSheet(spec.index(), spec.name()).needHead(false);
			if (spec.hidden()) {
				builder.registerWriteHandler(new HiddenSheetHandler());
			}
			writer.write(spec.rows(), builder.build());
		}
		writer.finish();
		return out.toByteArray();
	}

	public record SheetSpec(int index, String name, boolean hidden, List<List<WriteCellData<?>>> rows) {
	}

	private static final class HiddenSheetHandler implements SheetWriteHandler {

		@Override
		public void afterSheetCreate(SheetWriteHandlerContext context) {
			var sheet = context.getWriteSheetHolder().getSheet();
			sheet.getWorkbook().setSheetHidden(sheet.getWorkbook().getSheetIndex(sheet), true);
		}

	}

}
