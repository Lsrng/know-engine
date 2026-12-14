package cn.gzhu.know.excel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

/**
 * 用应用账号在独立库 {@code know_tabular} 里建表与写入，SQL 由 MyBatis-Plus 的 Mapper 执行；
 * 只读账号由维护者单独创建，只在该库有 SELECT。
 */
@Component
public class MybatisSheetTableGateway implements SheetTableGateway {

	private final SheetTableMapper mapper;

	public MybatisSheetTableGateway(SheetTableMapper mapper) {
		this.mapper = mapper;
	}

	@Override
	public void drop(String tableName) {
		mapper.drop(SheetTables.require(tableName));
	}

	@Override
	public void create(String tableName, int columnCount) {
		mapper.create(SheetTables.require(tableName), columnCount);
	}

	@Override
	public void insert(String tableName, int columnCount, List<Object[]> rows) {
		mapper.insert(SheetTables.require(tableName), columnCount, values(columnCount, rows));
	}

	private List<Map<String, Object>> values(int columnCount, List<Object[]> rows) {
		List<Map<String, Object>> values = new ArrayList<>(rows.size());
		for (Object[] row : rows) {
			Map<String, Object> mapped = new LinkedHashMap<>(columnCount + 1);
			for (int index = 0; index <= columnCount; index++) {
				mapped.put(SheetTables.valueKey(index), index < row.length ? row[index] : null);
			}
			values.add(mapped);
		}
		return values;
	}

}
