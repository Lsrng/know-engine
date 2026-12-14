package cn.gzhu.know.excel;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.fesod.sheet.ExcelReader;
import org.apache.fesod.sheet.FesodSheet;
import org.apache.fesod.sheet.context.AnalysisContext;
import org.apache.fesod.sheet.enums.ReadDefaultReturnEnum;
import org.apache.fesod.sheet.metadata.data.ReadCellData;
import org.apache.fesod.sheet.read.builder.ExcelReaderSheetBuilder;
import org.apache.fesod.sheet.read.listener.ReadListener;
import org.springframework.stereotype.Component;

/**
 * 基于 Fesod 的流式解析实现。POI 只作为 Fesod 的传递依赖存在，这里不直接使用 POI API。
 */
@Component
public class FesodSheetParser implements ExcelSheetParser {

	static final int SAMPLE_ROWS = 100;

	@Override
	public List<SheetRef> sheets(byte[] content) {
		try (ExcelReader reader = FesodSheet.read(new ByteArrayInputStream(content))
			.readDefaultReturn(ReadDefaultReturnEnum.READ_CELL_DATA)
			.build()) {
			// 不用 ignoreHiddenSheet：它会重排 sheetNo，物理序号就丢了，物理表名与按序号读取都会错位。
			return reader.excelExecutor()
				.sheetList()
				.stream()
				.filter(sheet -> !sheet.isHidden() && !sheet.isVeryHidden())
				.map(sheet -> new SheetRef(sheet.getSheetNo(), sheet.getSheetName()))
				.toList();
		}
	}

	@Override
	public List<SampleRow> sample(byte[] content, int sheetIndex) {
		List<SampleRow> rows = new ArrayList<>(SAMPLE_ROWS);
		readSheet(content, sheetIndex, SAMPLE_ROWS, new ReadListener<Map<Integer, ReadCellData<?>>>() {
			@Override
			public void invoke(Map<Integer, ReadCellData<?>> data, AnalysisContext context) {
				rows.add(toSampleRow(context.readRowHolder().getRowIndex(), data));
			}

			@Override
			public void doAfterAllAnalysed(AnalysisContext context) {
			}
		});
		return rows;
	}

	@Override
	public void stream(byte[] content, int sheetIndex, int headerRowNo, int columnCount, RowSink sink) {
		readSheet(content, sheetIndex, null, new ReadListener<Map<Integer, ReadCellData<?>>>() {
			@Override
			public void invoke(Map<Integer, ReadCellData<?>> data, AnalysisContext context) {
				int rowNo = context.readRowHolder().getRowIndex() + 1;
				if (rowNo <= headerRowNo) {
					return;
				}
				sink.accept(rowNo, values(data, columnCount));
			}

			@Override
			public void doAfterAllAnalysed(AnalysisContext context) {
			}
		});
	}

	private void readSheet(byte[] content, int sheetIndex, Integer numRows,
			ReadListener<Map<Integer, ReadCellData<?>>> listener) {
		ExcelReaderSheetBuilder builder = FesodSheet.read(new ByteArrayInputStream(content))
			.readDefaultReturn(ReadDefaultReturnEnum.READ_CELL_DATA)
			.sheet(sheetIndex);
		builder.headRowNumber(0)
			.numRowsIfNotNull(numRows)
			.registerReadListener(listener)
			.doRead();
	}

	private SampleRow toSampleRow(int rowIndex, Map<Integer, ReadCellData<?>> data) {
		Map<Integer, SheetCell> cells = new LinkedHashMap<>();
		for (Map.Entry<Integer, ReadCellData<?>> entry : data.entrySet()) {
			SheetCell cell = CellValues.of(entry.getValue());
			if (cell.present()) {
				cells.put(entry.getKey(), cell);
			}
		}
		return new SampleRow(rowIndex + 1, cells);
	}

	private List<String> values(Map<Integer, ReadCellData<?>> data, int columnCount) {
		List<String> values = new ArrayList<>(columnCount);
		for (int index = 0; index < columnCount; index++) {
			ReadCellData<?> cell = data.get(index);
			SheetCell value = cell == null ? SheetCell.empty() : CellValues.of(cell);
			values.add(value.present() ? value.displayText() : null);
		}
		for (Map.Entry<Integer, ReadCellData<?>> entry : data.entrySet()) {
			if (entry.getKey() >= columnCount && CellValues.of(entry.getValue()).present()) {
				throw new SheetShapeException("记录行出现表头分析范围外的列");
			}
		}
		return values;
	}

}
