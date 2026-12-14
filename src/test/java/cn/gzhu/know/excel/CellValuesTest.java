package cn.gzhu.know.excel;

import java.math.BigDecimal;

import org.apache.fesod.sheet.metadata.data.DataFormatData;
import org.apache.fesod.sheet.metadata.data.ReadCellData;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CellValuesTest {

	@Test
	void rendersPercentByFormat() {
		SheetCell cell = CellValues.of(numberCell("0.125", (short) 10, "0.00%"));

		assertEquals(CellKind.NUMBER, cell.kind());
		assertEquals("12.50%", cell.displayText());
		assertEquals("0.00%", cell.formatString());
		assertTrue(cell.formatAvailable());
	}

	@Test
	void rendersThousandsAndDateByFormat() {
		SheetCell amount = CellValues.of(numberCell("1234", (short) 4, "#,##0.00"));
		SheetCell day = CellValues.of(numberCell("45296", (short) 164, "yyyy/m/d"));

		assertEquals("1,234.00", amount.displayText());
		assertEquals(CellKind.DATE, day.kind());
		assertEquals("2024/1/5", day.displayText());
	}

	@Test
	void fallsBackToPlainNumberWithoutFormat() {
		SheetCell cell = CellValues.of(new ReadCellData<>(new BigDecimal("100")));

		assertEquals("100", cell.displayText());
		assertEquals(CellKind.NUMBER, cell.kind());
		assertFalse(cell.formatAvailable());
		assertNull(cell.formatString());
	}

	@Test
	void stripsTrailingZerosFromDecimalTail() {
		SheetCell cell = CellValues.of(new ReadCellData<>(new BigDecimal("4.60000000000000")));

		assertEquals("4.6", cell.displayText());
	}

	@Test
	void keepsTextVerbatim() {
		SheetCell cell = CellValues.of(new ReadCellData<>("00123"));

		assertEquals(CellKind.TEXT, cell.kind());
		assertEquals("00123", cell.displayText());
	}

	@Test
	void blankTextIsEmpty() {
		assertEquals(CellKind.EMPTY, CellValues.of(new ReadCellData<>("  ")).kind());
		assertEquals(CellKind.EMPTY, CellValues.of(ReadCellData.newEmptyInstance()).kind());
	}

	private static ReadCellData<?> numberCell(String value, short index, String pattern) {
		ReadCellData<?> cell = new ReadCellData<>(new BigDecimal(value));
		DataFormatData format = new DataFormatData();
		format.setIndex(index);
		format.setFormat(pattern);
		cell.setDataFormatData(format);
		return cell;
	}

}
