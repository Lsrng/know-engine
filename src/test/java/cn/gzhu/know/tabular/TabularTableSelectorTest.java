package cn.gzhu.know.tabular;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabularTableSelectorTest {

	@Test
	void matchesColumnsWithUnitSuffixByBigramOverlap() {
		TabularTable sales = TabularFixtures.table("x1s0", "地区", "销售额（万元）", "数量");
		TabularTable inventory = TabularFixtures.table("x2s0", "商品", "库存量");

		List<TabularTable> selected = TabularTableSelector
			.select(List.of(sales, inventory), "华东区 2024 年 Q3 销售额多少");

		assertEquals(List.of(sales), selected);
	}

	@Test
	void matchesTableNameLiterally() {
		TabularTable sales = TabularFixtures.table("x1s0", "地区");

		assertEquals(List.of(sales), TabularTableSelector.select(List.of(sales), "x1s0 里有哪些数据"));
	}

	@Test
	void returnsEmptyWhenNoLiteralOverlap() {
		TabularTable inventory = TabularFixtures.table("x2s0", "商品", "库存量");

		assertTrue(TabularTableSelector.select(List.of(inventory), "公司年假怎么申请").isEmpty());
	}

	@Test
	void truncatesToFiveCandidatesOrderedByOverlapScore() {
		List<TabularTable> tables = new ArrayList<>();
		tables.add(TabularFixtures.table("x1s0", "销售", "数量", "地区"));
		tables.add(TabularFixtures.table("x2s0", "销售", "数量"));
		tables.add(TabularFixtures.table("x3s0", "销售", "金额"));
		tables.add(TabularFixtures.table("x4s0", "地区"));
		tables.add(TabularFixtures.table("x5s0", "客户"));
		tables.add(TabularFixtures.table("x6s0", "日期"));
		tables.add(TabularFixtures.table("x7s0", "利润"));

		List<TabularTable> selected = TabularTableSelector.select(tables, "销售 数量 地区 金额 客户 日期 利润");

		assertEquals(List.of("x1s0", "x2s0", "x3s0", "x4s0", "x5s0"),
				selected.stream().map(TabularTable::tableName).toList());
	}

}
