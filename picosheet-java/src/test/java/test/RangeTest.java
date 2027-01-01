/*
 * Picosheet: Spreadsheet engine for Java Applications
 * Copyright (C) 2011-2026 yusuke nishikawa
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package test;

import java.math.BigDecimal;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Range;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;

import junit.framework.TestCase;



public class RangeTest extends TestCase {

Book book;
Sheet sheet;
Table table;


	protected void setUp() throws Exception {
		super.setUp();
		book= new Book("myBook");
		sheet = book.addSheet("mySheet");
		table = sheet.addTable("myTable#", 10, 10);

		for (int rowPos = 1; rowPos <= table.getRowSize(); rowPos++) {
			for (int colPos = 1; colPos <= table.getColSize(); colPos++) {
				sheet.getTable("myTable#").getCell(rowPos, colPos)
					.setTextValue("R" + Integer.toString(rowPos) + "C" + Integer.toString(colPos));
			}
		}
	}

	protected void tearDown() throws Exception {
		super.tearDown();
	}



	public void testGetCell() {
		Range range = table.getRange("R1C1:R5C5");

		assertEquals("R1C1", range.getCell(1,1).getValueString());
		assertEquals("R2C2", range.getCell(2,2).getValueString());
		assertEquals("R5C5", range.getCell(5,5).getValueString());
		
	}

	public void testIllegalRangeGetCell() {
		// Rangeの範囲外を指定した場合エラーになること
		Range range = table.getRange("R1C1:R5C5");

		try {
			range.getCell(0,0);
		} catch (IllegalArgumentException e) {
			// OK
		}
		try {
			range.getCell(-1,-1);
		} catch (IllegalArgumentException e) {
			// OK
		}
		try {
			range.getCell(range.getRowSize() + 1, range.getColSize() + 1);
		} catch (IllegalArgumentException e) {
			// OK
		}
	}

	public void testGetRowArray() {
		// Rangeから行の配列を得られること
		Range range = table.getRange("R1C1:R5C6");

		Cell[] rowArray = range.getRowArray(1);
		assertEquals(6, rowArray.length);
	}

	public void testGetColArray() {
		// Rangeから列の配列を得られること
		Range range = table.getRange("R1C1:R5C6");

		Cell[] colArray = range.getColArray(1);
		assertEquals(5, colArray.length);
	}

	/**
	 * 行と列の配列のセルが、Rangeの中の同じ位置のセルであること
	 */
	public void testArrayCells() {
		for (String address : new String[] { "R1C1:R5C6", "R2C3:R6C5", "R9C9:R10C10", "R1C1:R10C10" }) {
			Range range = table.getRange(address);
			for (int rowPos = 1; rowPos <= range.getRowSize(); rowPos++) {
				Cell[] rowArray = range.getRowArray(rowPos);
				assertEquals(address, range.getColSize(), rowArray.length);
				for (int colPos = 1; colPos <= range.getColSize(); colPos++) {
					assertSame(address, range.getCell(rowPos, colPos), rowArray[colPos - 1]);
				}
			}
			for (int colPos = 1; colPos <= range.getColSize(); colPos++) {
				Cell[] colArray = range.getColArray(colPos);
				assertEquals(address, range.getRowSize(), colArray.length);
				for (int rowPos = 1; rowPos <= range.getRowSize(); rowPos++) {
					assertSame(address, range.getCell(rowPos, colPos), colArray[rowPos - 1]);
				}
			}
		}
		// 左上が R1C1 でない範囲の、最初と最後の列
		Range range = table.getRange("R2C3:R6C5");
		assertSame(table.getCell(2, 3), range.getColArray(1)[0]);
		assertSame(table.getCell(6, 5), range.getColArray(3)[4]);
	}

	public void testGetRowArrayValue() {
		// Rangeを通して得るセルが、対応するTableのセルと同一であること
		Range range = table.getRange("R2C2:R6C6");

		assertEquals("R2C2", range.getCell(1, 1).getValueString());
		assertTrue(range.getCell(1, 1) == table.getCell(2,2));
		
		assertEquals("R3C3", range.getCell(2, 2).getValueString());
		assertTrue(range.getCell(2, 2) == table.getCell(3,3));
		
		assertEquals("R6C6", range.getCell(5, 5).getValueString());
		assertTrue(range.getCell(5, 5) == table.getCell(6,6));
		
	}

	public void testFormulaCellReference() {
		// Rangeを通した場合でも、セルアドレスはTableを基準としていること
		Range range = table.getRange("R2C2:R6C6");

		table.getCell(1, 1).setNumberValue(1);
		table.getCell(1, 2).setNumberValue(2);
		range.getCell(1, 1).setFormula("R1C1+R1C2");
		assertEquals(new BigDecimal(3), range.getCell(1, 1).getValue().asNumber());
		
		
	}

}
