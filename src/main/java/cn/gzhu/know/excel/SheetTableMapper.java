package cn.gzhu.know.excel;

import java.util.List;
import java.util.Map;

import org.apache.ibatis.annotations.InsertProvider;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.UpdateProvider;

/**
 * 结构化表的动态 DDL/DML：表名与列数在运行时才确定，没有实体可映射，因此走 Provider 拼 SQL。
 */
@Mapper
public interface SheetTableMapper {

	@UpdateProvider(type = SheetTableSqlProvider.class, method = "drop")
	void drop(@Param("tableName") String tableName);

	@UpdateProvider(type = SheetTableSqlProvider.class, method = "create")
	void create(@Param("tableName") String tableName, @Param("columnCount") int columnCount);

	@InsertProvider(type = SheetTableSqlProvider.class, method = "insert")
	void insert(@Param("tableName") String tableName, @Param("columnCount") int columnCount,
			@Param("rows") List<Map<String, Object>> rows);

}
