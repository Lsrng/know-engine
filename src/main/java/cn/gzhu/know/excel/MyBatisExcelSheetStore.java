package cn.gzhu.know.excel;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作表与列元数据的 MyBatis 落库。重跑按文档整体替换，列随工作表一起删除。
 */
@Repository
public class MyBatisExcelSheetStore implements ExcelSheetStore {

	private static final int SAMPLE_VALUES_MAX = 512;

	private static final int ORIGINAL_NAME_MAX = 255;

	private static final int FORMAT_STRING_MAX = 128;

	private final ExcelSheetMapper sheetMapper;

	private final ExcelColumnMapper columnMapper;

	public MyBatisExcelSheetStore(ExcelSheetMapper sheetMapper, ExcelColumnMapper columnMapper) {
		this.sheetMapper = sheetMapper;
		this.columnMapper = columnMapper;
	}

	@Override
	public List<String> tableNames(long documentId) {
		return sheetMapper
			.selectList(Wrappers.<ExcelSheetEntity>lambdaQuery().eq(ExcelSheetEntity::getDocumentId, documentId))
			.stream()
			.map(ExcelSheetEntity::getTableName)
			.filter(Objects::nonNull)
			.toList();
	}

	@Override
	@Transactional
	public void replaceAll(long documentId, List<SheetRecord> sheets) {
		List<Long> sheetIds = sheetMapper
			.selectList(Wrappers.<ExcelSheetEntity>lambdaQuery().eq(ExcelSheetEntity::getDocumentId, documentId))
			.stream()
			.map(ExcelSheetEntity::getId)
			.toList();
		if (!sheetIds.isEmpty()) {
			columnMapper
				.delete(Wrappers.<ExcelColumnEntity>lambdaQuery().in(ExcelColumnEntity::getSheetId, sheetIds));
		}
		sheetMapper.delete(Wrappers.<ExcelSheetEntity>lambdaQuery().eq(ExcelSheetEntity::getDocumentId, documentId));

		LocalDateTime now = LocalDateTime.now();
		for (SheetRecord record : sheets) {
			ExcelSheetEntity sheet = toSheet(documentId, record, now);
			sheetMapper.insert(sheet);
			for (ColumnMeta column : record.columns()) {
				columnMapper.insert(toColumn(sheet.getId(), column, now));
			}
		}
	}

	@Override
	@Transactional
	public void deleteByDocument(long documentId) {
		List<Long> sheetIds = sheetMapper
			.selectList(Wrappers.<ExcelSheetEntity>lambdaQuery().eq(ExcelSheetEntity::getDocumentId, documentId))
			.stream()
			.map(ExcelSheetEntity::getId)
			.toList();
		if (!sheetIds.isEmpty()) {
			columnMapper
				.delete(Wrappers.<ExcelColumnEntity>lambdaQuery().in(ExcelColumnEntity::getSheetId, sheetIds));
		}
		sheetMapper.delete(Wrappers.<ExcelSheetEntity>lambdaQuery().eq(ExcelSheetEntity::getDocumentId, documentId));
	}

	private ExcelSheetEntity toSheet(long documentId, SheetRecord record, LocalDateTime now) {
		ExcelSheetEntity sheet = new ExcelSheetEntity();
		sheet.setDocumentId(documentId);
		sheet.setSheetIndex(record.sheetIndex());
		sheet.setSheetName(record.sheetName());
		sheet.setTableName(record.tableName());
		sheet.setStatus(record.status().name());
		sheet.setRowCount(record.rowCount());
		sheet.setColumnCount(record.columnCount());
		sheet.setHeaderRowNo(record.headerRowNo());
		sheet.setEvidence(record.evidence());
		sheet.setCreatedAt(now);
		return sheet;
	}

	private ExcelColumnEntity toColumn(long sheetId, ColumnMeta column, LocalDateTime now) {
		ExcelColumnEntity entity = new ExcelColumnEntity();
		entity.setSheetId(sheetId);
		entity.setColumnKey(column.columnKey());
		entity.setColumnIndex(column.columnIndex());
		entity.setOriginalName(truncate(column.originalName(), ORIGINAL_NAME_MAX));
		entity.setInferredType(column.inferredType().name());
		entity.setUnit(column.unit());
		entity.setFormatString(truncate(column.formatString(), FORMAT_STRING_MAX));
		entity.setFormatAvailable(column.formatAvailable());
		entity.setSampleValues(sampleValues(column.sampleValues()));
		entity.setCreatedAt(now);
		return entity;
	}

	private String sampleValues(List<String> values) {
		if (values.isEmpty()) {
			return null;
		}
		return truncate(String.join(", ", values), SAMPLE_VALUES_MAX);
	}

	private String truncate(String value, int max) {
		return value == null || value.length() <= max ? value : value.substring(0, max);
	}

}
