package cn.gzhu.know.tabular;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import cn.gzhu.know.excel.ExcelColumnEntity;
import cn.gzhu.know.excel.ExcelColumnMapper;
import cn.gzhu.know.excel.ExcelSheetEntity;
import cn.gzhu.know.excel.ExcelSheetMapper;
import cn.gzhu.know.excel.InferredType;
import cn.gzhu.know.excel.SheetStatus;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Repository;

/**
 * 从 {@code excel_sheet} / {@code excel_column} 读取 READY 的工作表与列元数据。
 */
@Repository
public class MyBatisTabularCatalog implements TabularCatalog {

	private final ExcelSheetMapper sheetMapper;

	private final ExcelColumnMapper columnMapper;

	public MyBatisTabularCatalog(ExcelSheetMapper sheetMapper, ExcelColumnMapper columnMapper) {
		this.sheetMapper = sheetMapper;
		this.columnMapper = columnMapper;
	}

	@Override
	public List<TabularTable> readyTables() {
		List<ExcelSheetEntity> sheets = sheetMapper
			.selectList(Wrappers.<ExcelSheetEntity>lambdaQuery()
				.eq(ExcelSheetEntity::getStatus, SheetStatus.READY.name())
				.orderByAsc(ExcelSheetEntity::getDocumentId)
				.orderByAsc(ExcelSheetEntity::getSheetIndex));
		if (sheets.isEmpty()) {
			return List.of();
		}
		List<Long> sheetIds = sheets.stream().map(ExcelSheetEntity::getId).toList();
		Map<Long, List<ExcelColumnEntity>> columnsBySheet = new LinkedHashMap<>();
		for (ExcelColumnEntity column : columnMapper.selectList(Wrappers.<ExcelColumnEntity>lambdaQuery()
			.in(ExcelColumnEntity::getSheetId, sheetIds)
			.orderByAsc(ExcelColumnEntity::getColumnIndex))) {
			columnsBySheet.computeIfAbsent(column.getSheetId(), key -> new ArrayList<>()).add(column);
		}
		List<TabularTable> tables = new ArrayList<>(sheets.size());
		for (ExcelSheetEntity sheet : sheets) {
			if (sheet.getTableName() == null || sheet.getTableName().isBlank()) {
				continue;
			}
			tables.add(toTable(sheet, columnsBySheet.getOrDefault(sheet.getId(), List.of())));
		}
		return tables;
	}

	private TabularTable toTable(ExcelSheetEntity sheet, List<ExcelColumnEntity> columns) {
		List<TabularColumn> mapped = new ArrayList<>(columns.size());
		for (ExcelColumnEntity column : columns) {
			mapped.add(new TabularColumn(column.getColumnKey(), column.getOriginalName(), typeOf(column),
					column.getUnit(), column.getFormatString(), Boolean.TRUE.equals(column.getFormatAvailable())));
		}
		return new TabularTable(sheet.getDocumentId(), sheet.getSheetIndex(), sheet.getSheetName(),
				sheet.getTableName(), sheet.getRowCount() == null ? 0 : sheet.getRowCount(), mapped);
	}

	private InferredType typeOf(ExcelColumnEntity column) {
		try {
			return InferredType.valueOf(column.getInferredType());
		}
		catch (RuntimeException ex) {
			return InferredType.TEXT;
		}
	}

}
