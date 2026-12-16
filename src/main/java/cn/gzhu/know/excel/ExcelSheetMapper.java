package cn.gzhu.know.excel;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ExcelSheetMapper extends BaseMapper<ExcelSheetEntity> {

	@Select("SELECT s.id AS id, s.document_id AS documentId, s.sheet_index AS sheetIndex, "
			+ "s.sheet_name AS sheetName, s.table_name AS tableName, s.status AS status, "
			+ "s.row_count AS rowCount, s.column_count AS columnCount, "
			+ "s.header_row_no AS headerRowNo, s.evidence AS evidence, s.created_at AS createdAt "
			+ "FROM excel_sheet s INNER JOIN document d ON d.id = s.document_id "
			+ "WHERE s.status = #{status} AND d.deleted_at IS NULL "
			+ "ORDER BY s.document_id ASC, s.sheet_index ASC")
	List<ExcelSheetEntity> selectByStatusWithActiveDocument(@Param("status") String status);
}
