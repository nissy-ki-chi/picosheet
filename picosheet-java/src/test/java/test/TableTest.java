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
/**
 *
 */
package test;

import java.math.BigDecimal;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Range;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.Cell.CellStatus;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import junit.framework.TestCase;

/**
 * @author yusuke nishikawa
 *
 */
public class TableTest extends TestCase {

	Book book;
	Sheet sheet;
	Table table;

	/* (非 Javadoc)
	 * @see junit.framework.TestCase#setUp()
	 */
	protected void setUp() throws Exception {
		super.setUp();
		book= new Book("myBook");
		sheet = book.addSheet("mySheet");
		table = sheet.addTable("myTable#", 15, 10);

	}

	protected void tearDown() throws Exception {
		super.tearDown();
	}

	public void testCreateTable() {
		// テーブルが作成できること
		sheet.addTable("newTable1#", 1, 1);
		sheet.addTable("newTable2#", 1, 2);
		sheet.addTable("newTable3#", 2, 1);
		sheet.addTable("newTable4#", 10, 10);
		sheet.addTable("newTable5#", 1000, 10);
	}

	public void testCreateTable2() {
		// テーブルのサイズが行、列とも1以上であること
		try {
			sheet.addTable("fugaTable#", 0, 0);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		fail();
	}
	public void testCreateTable3() {
		// テーブルのサイズが行、列とも1以上であること
		try {
			sheet.addTable("fugaTable#", 1, 0);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		fail();
	}
	public void testCreateTable4() {
		// テーブルのサイズが行、列とも1以上であること
		try {
			sheet.addTable("fugaTable#", 0, 1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		fail();
	}
	public void testCreateTable5() {
		// テーブルのサイズが行、列とも1以上であること
		try {
			sheet.addTable("fugaTable#", -1, 1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		fail();
	}
	public void testCreateTable6() {
		// テーブルのサイズが行、列とも1以上であること
		try {
			sheet.addTable("fugaTable#", 1, -1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		fail();
	}

	public void testCreateSameNameTable() throws ReferenceNotFoundException {
		// 同じ名前のテーブルを作成しようとした場合、既存のテーブルが返されること
		Table alreadyTable = sheet.addTable("alreadyCreated#", 3, 4);
		sheet.getCell("alreadyCreated#R1C1").setNumberValue(123);
		assertEquals(new BigDecimal("123"), sheet.getCell("alreadyCreated#R1C1").getValue().asNumber());
		assertEquals(3, alreadyTable.getRowSize());
		assertEquals(4, alreadyTable.getColSize());

		Table renew_alreadyTable = sheet.addTable("alreadyCreated#", 10, 10);
		assertSame(alreadyTable, renew_alreadyTable);
		assertEquals(new BigDecimal("123"), sheet.getCell("alreadyCreated#R1C1").getValue().asNumber());
		assertEquals(3, renew_alreadyTable.getRowSize());
		assertEquals(4, renew_alreadyTable.getColSize());
	}

	public void testReCreateTable() {
		// 同じ名前のテーブルを作成しようとしたとき、すでに作成済みのテーブルが返されること
		Table table1 = sheet.addTable("newTable#", 4, 4);
		Table table2 = sheet.addTable("newTable#", 4, 4);
		Table table3 = sheet.addTable("newTable#", 10, 10);
		assertSame(table1, table2);
		assertSame(table1, table3);
		assertSame(table2, table3);
	}

	public void testDeleteTable(){
		// テーブルを、名前でもオブジェクトでも削除できること
		sheet.addTable("newTable#", 2, 2);
		sheet.deleteTable("newTable#");
		assertFalse(sheet.tableExists("newTable#"));
		Table newTable = sheet.addTable("newTable#", 2, 2);
		sheet.deleteTable("mySheet!newTable#");
		assertFalse(sheet.tableExists("newTable#"));
		// もう消えているテーブルのオブジェクトで、同じ名前の新しいテーブルは消えない
		Table second = sheet.addTable("newTable#", 1, 1);
		sheet.deleteTable(newTable);
		assertSame(second, sheet.getTable("newTable#"));
		sheet.deleteTable(second);
		assertFalse(sheet.tableExists("newTable#"));
	}

	public void testDeleteTable2(){
		// 存在しないテーブルを削除しようとした場合、何も起こらないこと
		sheet.addTable("newTable#", 2, 2);
		sheet.deleteTable("nothing#");
		assertTrue(sheet.tableExists("newTable#"));
	}

	/**
	 * テーブルを作ると、先に書いた式が再計算され、消すと参照のエラーになること
	 */
	public void testFormulaFollowsTableCreationAndDeletion() {
		Cell sum = sheet.addCell("sum").setFormula("SUM(later#)");
		Cell one = sheet.addCell("one").setFormula("later#R2C1+1");
		assertEquals(ErrorKind.INVALID_REFERENCE, sum.getValue().asErrorKind());
		Table later = sheet.addTable("later#", 2, 1);
		assertEquals("0", sum.getValueString());
		assertEquals("1", one.getValueString());
		later.getCell(2, 1).setNumberValue(5);
		assertEquals("5", sum.getValueString());
		assertEquals("6", one.getValueString());
		later.getCell(1, 1).setFormula("SUM(myTable#)+R2C1");
		assertEquals("10", sum.getValueString());
		sheet.deleteTable("later#");
		assertEquals(ErrorKind.INVALID_REFERENCE, sum.getValue().asErrorKind());
		assertEquals(ErrorKind.INVALID_REFERENCE, one.getValue().asErrorKind());
		// 同じ名前で作り直せる
		sheet.addTable("later#", 1, 1).getCell(1, 1).setNumberValue(3);
		assertEquals("3", sum.getValueString());
		assertEquals(ErrorKind.INVALID_REFERENCE, one.getValue().asErrorKind());
	}

	/**
	 * どの行数でも、指定したとおりの行ができ、すべての行を読み書きできること(#7。前は20行ごとの境目で壊れていた)
	 */
	public void testRowSizes() {
		for (int size : new int[] { 1, 19, 20, 21, 39, 40, 41, 60, 61, 1000 }) {
			String name = "size" + size + "#";
			assertRows(sheet.addTable(name, size, 2), name, size);
			for (int added : new int[] { 1, 5, 20, 21, 40 }) {
				String addedName = "size" + size + "plus" + added + "#";
				assertRows(sheet.addTable(addedName, size, 2).addRow(added), addedName, size + added);
			}
		}
	}

	private void assertRows(Table target, String name, int size) {
		assertEquals(name, size, target.getRowSize());
		assertEquals(name, size * 2, target.getCells().size());
		for (int row = 1; row <= size; row++) {
			assertEquals(name + "R" + row + "C2", target.getCell(row, 2).getName());
			assertSame(target.getCell(row, 2), sheet.getCell(name + "R" + row + "C2"));
		}
		target.getCell(size, 1).setNumberValue(size);
		Cell sum = sheet.addCell("sum").setFormula("SUM(" + name + ")");
		assertEquals(String.valueOf(size), sum.getValueString());
		assertEquals(String.valueOf(size * 2 - 1), sheet.addCell("blank").setFormula("COUNTIF(" + name + ",\"=\")").getValueString());
	}

	/**
	 * 行を足すと、足した行も参照している式の計算に入ること
	 */
	public void testAddRowRecalculates() {
		Table t = sheet.addTable("t#", 3, 1);
		Cell sum = sheet.addCell("sum").setFormula("SUM(t#)");
		Cell column = sheet.addCell("column").setFormula("COUNT(t#RxC1)");
		Cell fixed = sheet.addCell("fixed").setFormula("SUM(t#R1C1:R4C1)");
		Cell fourth = sheet.addCell("fourth").setFormula("t#R4C1");
		Cell inTable = t.getCell(1, 1).setFormula("R4C1*2");
		assertEquals(ErrorKind.INVALID_REFERENCE, fourth.getValue().asErrorKind());
		assertEquals(ErrorKind.INVALID_REFERENCE, inTable.getValue().asErrorKind());
		assertEquals(ErrorKind.INVALID_REFERENCE, fixed.getValue().asErrorKind());
		t.addRow();
		assertTrue(fourth.getValue() instanceof Value.Empty);
		t.getCell(4, 1).setNumberValue(10);
		assertEquals("10", fourth.getValueString());
		assertEquals("20", inTable.getValueString());
		assertEquals("30", sum.getValueString());
		assertEquals("30", fixed.getValueString());
		assertEquals("2", column.getValueString());
		t.addRow(30);
		t.getCell(34, 1).setNumberValue(1);
		assertEquals("31", sum.getValueString());
		assertEquals("30", fixed.getValueString());
		assertEquals("3", column.getValueString());
	}

	/**
	 * 再計算を止めている間に行を足しても、再開すると正しくなること
	 */
	public void testAddRowWhileRecalcIsDisabled() {
		Table t = sheet.addTable("t#", 1, 1);
		Cell sum = sheet.addCell("sum").setFormula("SUM(t#)");
		book.recalcDisable();
		t.addRow(25);
		t.getCell(26, 1).setNumberValue(7);
		book.recalcEnable();
		assertEquals("7", sum.getValueString());
		t.getCell(26, 1).setNumberValue(8);
		assertEquals("8", sum.getValueString());
	}

	public void testAddRow() {
		// テーブルに行を追加できること
		table.getCell(15, 10).setNumberValue(3);
		table.addRow();
		assertEquals(16, table.getRowSize());
		table.addRow(1);
		table.addRow(100);
		assertEquals(117, table.getRowSize());
		assertEquals(new BigDecimal("3"), table.getCell(15, 10).getValue().asNumber());
		assertTrue(table.getCell(117, 10).getValue() instanceof Value.Empty);
		for (int count : new int[] { 0, -1 }) {
			try {
				table.addRow(count);
				fail();
			} catch (IllegalArgumentException e) {
				assertEquals(117, table.getRowSize());
			}
		}
	}

	/**
	 * 列を足すと、足した列のセルがすべて使え、式の計算にも入ること
	 */
	public void testAddColumnCells() {
		Table t = sheet.addTable("t#", 2, 2);
		Cell sum = sheet.addCell("sum").setFormula("SUM(t#R2Cx)");
		Cell third = sheet.addCell("third").setFormula("t#R2C3");
		assertEquals(ErrorKind.INVALID_REFERENCE, third.getValue().asErrorKind());
		t.addColumn();
		assertEquals("t#R2C3", t.getCell(2, 3).getName());
		t.getCell(2, 3).setNumberValue(4);
		assertEquals("4", sum.getValueString());
		assertEquals("4", third.getValueString());
		t.addColumn(3);
		assertEquals(6, t.getColSize());
		for (int column = 1; column <= 6; column++) {
			assertEquals("t#R1C" + column, t.getCell(1, column).getName());
		}
		t.getCell(2, 6).setNumberValue(1);
		assertEquals("5", sum.getValueString());
		// 後から足した行も、同じ列数になる
		t.addRow();
		assertEquals("t#R3C6", t.getCell(3, 6).getName());
	}

	/**
	 * どの位置に挿入しても行がずれ、式は同じセルを指し続けること
	 */
	public void testInsertRowPositions() {
		for (int size : new int[] { 3, 20, 45 }) {
			for (int position : new int[] { 1, 2, size, size + 1, size + 10 }) {
				String name = "ins" + size + "at" + position + "#";
				Table t = sheet.addTable(name, size, 1);
				for (int row = 1; row <= size; row++) {
					t.getCell(row, 1).setNumberValue(row);
				}
				Cell sum = sheet.addCell("sum").setFormula("SUM(" + name + ")");
				Cell last = sheet.addCell("last").setFormula(name + "R" + size + "C1");
				t.insertRow(position, 5);
				assertEquals(size + 5, t.getRowSize());
				int inserted = Math.min(position, size + 1);
				for (int row = 1; row <= size + 5; row++) {
					String expected = row < inserted ? String.valueOf(row) : row < inserted + 5 ? "" : String.valueOf(row - 5);
					assertEquals(name + row, expected, t.getCell(row, 1).getValueString());
					assertEquals(name + "R" + row + "C1", t.getCell(row, 1).getName());
				}
				assertEquals(String.valueOf(size), last.getValueString());
				t.getCell(inserted, 1).setNumberValue(1000);
				assertEquals(String.valueOf(size * (size + 1) / 2 + 1000), sum.getValueString());
			}
		}
		try {
			table.insertRow(0);
			fail();
		} catch (IllegalArgumentException e) {
			// OK
		}
		try {
			table.insertColumn(0);
			fail();
		} catch (IllegalArgumentException e) {
			// OK
		}
	}

	/**
	 * 列を挿入しても、式は同じセルを指し続けること。最後の列の前にも挿入できること
	 */
	public void testInsertColumnRecalculates() {
		Table t = sheet.addTable("t#", 1, 3);
		for (int column = 1; column <= 3; column++) {
			t.getCell(1, column).setNumberValue(column);
		}
		Cell third = sheet.addCell("third").setFormula("t#R1C3");
		Cell sum = sheet.addCell("sum").setFormula("SUM(t#)");
		t.insertColumn(3);
		assertEquals("3", third.getValueString());
		assertEquals("=t#R1C4", third.getFormula());
		assertEquals("t#R1C4", t.getCell(1, 4).getName());
		t.getCell(1, 4).setNumberValue(30);
		assertEquals("33", sum.getValueString());
	}

	public void testAddColumn() {
		// テーブルに列を追加できること
		table.addColumn(1);
		table.getCell(1, 10);
		table.getCell(10, 10);
		table.getCell(14, 10);
		table.addColumn(1);
		table.addColumn(100);
		try {
			table.addColumn(-1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
	}

	public void testInsertRow() throws IllegalStateException, ReferenceNotFoundException {
		// テーブルに行を挿入できること
		table.getCell(1, 1).setNumberValue(10);
		table.insertRow(1);
		assertTrue(table.getCell(1, 1).getValue() instanceof Value.Empty);
		assertEquals(new BigDecimal("10"), table.getCell(2, 1).getValue().asNumber());
		assertEquals(new BigDecimal("10"), sheet.getCell("myTable#R2C1").getValue().asNumber());
		table.insertRow(1);
		assertEquals(new BigDecimal("10"), table.getCell(3, 1).getValue().asNumber());
		table.insertRow(5);
		assertEquals(new BigDecimal("10"), table.getCell(3, 1).getValue().asNumber());
	}

	public void testInsertRow2() {
		// 不正な挿入位置指定でエラーになること
		try {
			table.insertRow(-1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		// NG
		fail();
	}

	public void testInsertRow3() {
		// テーブルの行数より大きな挿入位置指定でエラーにならないこと
		try {
			int rowSize = table.getRowSize();
			// 末尾に1行追加
			table.insertRow(rowSize + 10);
		} catch (IllegalArgumentException e) {
			// NG
			fail();
		}
		// OK
		return;
	}


	public void testInsertRow4() throws IllegalStateException, ReferenceNotFoundException {
		// テーブルに行を挿入できること
		table.getCell(1, 1).setNumberValue(10);
		table.insertRow(1, 1);
		assertTrue(table.getCell(1, 1).getValue() instanceof Value.Empty);
		assertEquals(new BigDecimal("10"), table.getCell(2, 1).getValue().asNumber());
		assertEquals(new BigDecimal("10"), sheet.getCell("myTable#R2C1").getValue().asNumber());
		table.insertRow(1, 10);
		assertTrue(table.getCell(1, 1).getValue() instanceof Value.Empty);
		assertEquals(new BigDecimal("10"), table.getCell(12, 1).getValue().asNumber());
		assertEquals(new BigDecimal("10"), sheet.getCell("myTable#R12C1").getValue().asNumber());
		table.insertRow(5, 3);
		assertTrue(table.getCell(1, 1).getValue() instanceof Value.Empty);
		assertEquals(new BigDecimal("10"), table.getCell(15, 1).getValue().asNumber());
		assertEquals(new BigDecimal("10"), sheet.getCell("myTable#R15C1").getValue().asNumber());
	}

	public void testInsertRow5() {
		// 不正な挿入位置指定でエラーになること
		try {
			table.insertRow(-1, 1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		// NG
		fail();
	}

	public void testInsertRow7() {
		// 不正な挿入行数指定でエラーになること
		try {
			table.insertRow(1, -1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		// NG
		fail();
	}

	public void testInsertColumn() throws IllegalStateException, ReferenceNotFoundException {
		// テーブルに列を挿入できること
		table.getCell(1, 1).setNumberValue(10);
		table.insertColumn(1);
		assertTrue(table.getCell(1, 1).getValue() instanceof Value.Empty);
		assertEquals(new BigDecimal("10"), table.getCell(1, 2).getValue().asNumber());
		assertEquals(new BigDecimal("10"), sheet.getCell("myTable#R1C2").getValue().asNumber());
		table.insertColumn(1);
		assertEquals(new BigDecimal("10"), table.getCell(1, 3).getValue().asNumber());
		table.insertColumn(5);
		assertEquals(new BigDecimal("10"), table.getCell(1, 3).getValue().asNumber());
	}


	public void testInsertColumn2() {
		// 不正な挿入位置指定でエラーになること
		try {
			table.insertColumn(-1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		// NG
		fail();
	}

	public void testInsertColumn3() {
		// テーブルの列数より大きな挿入位置指定でエラーになること
		try {
			table.insertColumn(11);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		// NG
		fail();
	}


	public void testInsertColumn4() throws IllegalStateException, ReferenceNotFoundException {
		// テーブルに列を挿入できること
		table.getCell(1, 1).setNumberValue(10);
		table.insertColumn(1, 1);
		assertTrue(table.getCell(1, 1).getValue() instanceof Value.Empty);
		assertEquals(new BigDecimal("10"), table.getCell(1, 2).getValue().asNumber());
		assertEquals(new BigDecimal("10"), sheet.getCell("myTable#R1C2").getValue().asNumber());
		table.insertColumn(1, 10);
		assertTrue(table.getCell(1, 1).getValue() instanceof Value.Empty);
		assertEquals(new BigDecimal("10"), table.getCell(1, 12).getValue().asNumber());
		assertEquals(new BigDecimal("10"), sheet.getCell("myTable#R1C12").getValue().asNumber());
		table.insertColumn(5, 4);
		assertTrue(table.getCell(1, 1).getValue() instanceof Value.Empty);
		assertEquals(new BigDecimal("10"), table.getCell(1, 16).getValue().asNumber());
		assertEquals(new BigDecimal("10"), sheet.getCell("myTable#R1C16").getValue().asNumber());
	}

	public void testInsertColumn5() {
		// 不正な挿入位置指定でエラーになること
		try {
			table.insertColumn(-1, 1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		// NG
		fail();
	}

	public void testInsertColumn6() {
		// テーブルの列数より大きな挿入位置指定でエラーになること
		try {
			table.insertColumn(16, 1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		// NG
		fail();
	}

	public void testInsertColumn7() {
		// 不正な挿入列数指定でエラーになること
		try {
			table.insertColumn(1, -1);
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		// NG
		fail();
	}


	public void testGetTableCell() throws ReferenceNotFoundException {
		// アドレス付きテーブル名でセルが取得できること
		sheet.getCell("myTable#R1C1");
		sheet.getCell("myTable#R1C2");
		sheet.getCell("myTable#R9C9");
	}

	public void testGetTableCell2() throws ReferenceNotFoundException {
		// アドレス付きテーブル名で作成した範囲外のセルが取得できないこと
		try {
			sheet.getCell("myTable#R1C11");
		} catch (ReferenceNotFoundException e) {
			// OK
			return;
		}
		fail();
	}

	public void testGetTableCell3() throws ReferenceNotFoundException {
		// アドレス付きテーブル名で作成した範囲外のセルが取得できないこと
		try {
			sheet.getCell("myTable#R1R1");
		} catch (ReferenceNotFoundException e) {
			// OK
			return;
		}
		fail();
	}

	public void testSetTableCell() throws ReferenceNotFoundException {
		// アドレスつきテーブル名指定で得たセルに値をセットできること
		sheet.getCell("myTable#R1C1").setNumberValue(10);
		sheet.getCell("myTable#R1C2").setNumberValue(20);
	}


	public void testTableCellCalc() throws ReferenceNotFoundException {
		// アドレスつきテーブル名指定でセルの計算ができること
		sheet.getCell("myTable#R1C1").setNumberValue(10);
		sheet.getCell("myTable#R1C2").setNumberValue(20);

		sheet.getCell("myTable#R1C3").setFormula("myTable#R1C1+myTable#R1C2");
		assertEquals(new BigDecimal("30"), sheet.getCell("myTable#R1C3").getValue().asNumber());

		sheet.getCell("myTable#R1C3").setFormula("1 + myTable#R1C1 + myTable#R1C2 + 2");
		assertEquals(new BigDecimal("33"), sheet.getCell("myTable#R1C3").getValue().asNumber());

	}

	public void testTableCellCalc2() throws ReferenceNotFoundException {
		// アドレスつきテーブル名指定でセルの計算ができること
		Cell r1c1 = sheet.getCell("myTable#R1C1").setNumberValue(10);
		Cell r1c2 = sheet.getCell("myTable#R1C2").setNumberValue(20);

		sheet.getCell("myTable#R1C3").setFormula("myTable#R1C1+myTable#R1C2");
		assertEquals(new BigDecimal("30"), sheet.getCell("myTable#R1C3").getValue().asNumber());

		r1c1.setNumberValue(11);
		assertEquals(new BigDecimal("31"), sheet.getCell("myTable#R1C3").getValue().asNumber());
		r1c2.setNumberValue(22);
		assertEquals(new BigDecimal("33"), sheet.getCell("myTable#R1C3").getValue().asNumber());
	}


	public void testFunctionCalc() throws ReferenceNotFoundException {
		// 関数にアドレス付きテーブル名指定が使えること
		Cell r1c1 = sheet.getCell("myTable#R1C1").setNumberValue(10);
		Cell r1c2 = sheet.getCell("myTable#R1C2").setNumberValue(20);

		sheet.getCell("myTable#R1C3").setFormula("SUM(myTable#R1C1,myTable#R1C2)");
		assertEquals(new BigDecimal("30"), sheet.getCell("myTable#R1C3").getValue().asNumber());

		Cell r2c5 = sheet.getCell("myTable#R2C5").setNumberValue(100);
		sheet.getCell("myTable#R1C3").setFormula("SUM(myTable#R1C1,myTable#R1C2, myTable#R2C5)");
		assertEquals(new BigDecimal("130"), sheet.getCell("myTable#R1C3").getValue().asNumber());

		r1c1.setNumberValue(11);
		r1c2.setNumberValue(21);
		r2c5.setNumberValue(101);
		assertEquals(new BigDecimal("133"), sheet.getCell("myTable#R1C3").getValue().asNumber());

	}

	public void testFunctionRangeCalc() throws ReferenceNotFoundException {

		for (int rowPos = 1; rowPos <= table.getRowSize(); rowPos++) {
			for (int colPos = 1; colPos <= table.getColSize(); colPos++) {
				sheet.getTable("myTable#").getCell(rowPos, colPos)
					.setNumberValue(1);
			}
		}

		Cell calcCell = sheet.addCell("calcCell");
		assertEquals(new BigDecimal("150"), calcCell.setFormula("SUM(myTable#)").getValue().asNumber());
		assertEquals(new BigDecimal("150"), calcCell.setFormula("SUM(myTable#R1C1:RxCx)").getValue().asNumber());

		assertEquals(new BigDecimal("10"), calcCell.setFormula("SUM(myTable#R1Cx)").getValue().asNumber());
		assertEquals(new BigDecimal("15"), calcCell.setFormula("SUM(myTable#RxC1)").getValue().asNumber());

		assertEquals(new BigDecimal("1"), calcCell.setFormula("SUM(myTable#R1C1)").getValue().asNumber());
		assertEquals(new BigDecimal("1"), calcCell.setFormula("SUM(myTable#R2C2)").getValue().asNumber());
		assertEquals(new BigDecimal("1"), calcCell.setFormula("SUM(myTable#R9C4)").getValue().asNumber());

		assertEquals(new BigDecimal("20"), calcCell.setFormula("SUM(myTable#R1C1:R2C10)").getValue().asNumber());
		assertEquals(new BigDecimal("9"), calcCell.setFormula("SUM(myTable#R6C6:R8C8)").getValue().asNumber());

	}

	public void testCreateRange() throws ReferenceNotFoundException {
		// テーブルからレンジを作成できること
		Table table = sheet.addTable("hogeTable#", 10,12);

		Range range;

		// すべて
//		range = table.getRange("RC");
//		assertEquals(10, range.getRowSize());
//		assertEquals(12, range.getColSize());
		range = table.getRange("R1C1:RxCx");
		assertEquals(10, range.getRowSize());
		assertEquals(12, range.getColSize());

		// 1行
		range = table.getRange("R3Cx");
		assertEquals(1, range.getRowSize());
		assertEquals(12, range.getColSize());
		// 1列
		range = table.getRange("RxC4");
		assertEquals(10, range.getRowSize());
		assertEquals(1, range.getColSize());

		// 複数行
		range = table.getRange("R3C1:R6Cx");
		assertEquals(4, range.getRowSize());
		assertEquals(12, range.getColSize());
		// 複数列
		range = table.getRange("R1C3:RxC6");
		assertEquals(10, range.getRowSize());
		assertEquals(4, range.getColSize());

		// 指定範囲
		range = table.getRange("R1C1:R1C1");
		assertEquals(1, range.getRowSize());
		assertEquals(1, range.getColSize());
		range = table.getRange("R1C1:R2C2");
		assertEquals(2, range.getRowSize());
		assertEquals(2, range.getColSize());
		range = table.getRange("R3C2:R5C4");
		assertEquals(3, range.getRowSize());
		assertEquals(3, range.getColSize());
		range = table.getRange("R4C3:R6Cx");
		assertEquals(3, range.getRowSize());
		assertEquals(10, range.getColSize());
		range = table.getRange("R4C3:RxC7");
		assertEquals(7, range.getRowSize());
		assertEquals(5, range.getColSize());
		range = table.getRange("R4C3:RxCx");
		assertEquals(7, range.getRowSize());
		assertEquals(10, range.getColSize());

	}

	public void testCreateRange2() {
		// 不正な範囲指定文字列が渡された場合エラーとなること
		Table table = sheet.addTable("hogeTable#", 10,12);

		try {
			table.getRange("asdf");
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
	}

	public void testCreateRange3() {
		// 不正な範囲指定文字列が渡された場合エラーとなること
		// 今のところ、レンジ指定は大文字のRとCのみ許されている
		Table table = sheet.addTable("hogeTable#", 10,12);

		try {
			table.getRange("r3c2:r5c4");
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
	}


	public void testBadRange() {
		// 不正なレンジ指定をした場合例外がスローされること
		Table table = sheet.addTable("myTable#", 10, 10);

		try {
			table.getRange("a1");
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		fail("不正なレンジ指定なのに例外が発生していない");
	}

	public void testBadRange2() {
		// 不正なレンジ指定をした場合例外がスローされること
		Table table = sheet.addTable("myTable#", 10, 10);

		try {
			table.getRange("r1c1");
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		fail("不正なレンジ指定なのに例外が発生していない");
	}

	public void testBadRang3() {
		// 不正なレンジ指定をした場合例外がスローされること
		Table table = sheet.addTable("myTable#", 10, 10);

		try {
			table.getRange("R5C5:R1C1");
		} catch (IllegalArgumentException e) {
			// OK
			return;
		}
		fail("不正なレンジ指定なのに例外が発生していない");
	}


	public void testCollectionCount() {
		// getCellsで正しいセル数が返されること
		assertEquals(150, table.getRange().getCells().size());

		assertEquals(1, table.getRange("R1C1:R1C1").getCells().size());

		assertEquals(10, table.getRange("R1Cx").getCells().size());
		assertEquals(15, table.getRange("RxC1").getCells().size());

		assertEquals(25, table.getRange("R2C2:R6C6").getCells().size());
	}


	public void testRangeCalc() throws ReferenceNotFoundException {

		// 範囲を使った計算式がある場合、範囲内のセルの値が更新されたらその式の結果も更新されること
		for (int rowPos = 1; rowPos <= table.getRowSize(); rowPos++) {
			for (int colPos = 1; colPos <= table.getColSize(); colPos++) {
				sheet.getTable("myTable#").getCell(rowPos, colPos)
					.setNumberValue(1);
			}
		}

		Cell sumTotal = sheet.addCell("sumTotal").setFormula("SUM(myTable#)");
		Cell sumRange1 = sheet.addCell("sumRange1").setFormula("SUM(myTable#R1C1:RxC1)");
		assertEquals(new BigDecimal("150"), sumTotal.getValue().asNumber());
		assertEquals(new BigDecimal("15"), sumRange1.getValue().asNumber());

		table.getCell(1, 1).setNumberValue(10);
		assertEquals(new BigDecimal("24"), sumRange1.getValue().asNumber());

		table.getCell(1, 4).setNumberValue(10);
		assertEquals(new BigDecimal("24"), sumRange1.getValue().asNumber());

		table.getCell(4, 1).setNumberValue(10);
		assertEquals(new BigDecimal("177"), sumTotal.getValue().asNumber());
		assertEquals(new BigDecimal("33"), sumRange1.getValue().asNumber());

		Cell sumRange2 = sheet.addCell("sumRange2").setFormula("SUM(myTable#R6C1:R10Cx)");
		assertEquals(new BigDecimal("50"), sumRange2.getValue().asNumber());

		table.getCell(6, 1).setNumberValue(10);
		assertEquals(new BigDecimal("186"), sumTotal.getValue().asNumber());
		assertEquals(new BigDecimal("42"), sumRange1.getValue().asNumber());
		assertEquals(new BigDecimal("59"), sumRange2.getValue().asNumber());

		table.getCell(7, 9).setNumberValue(10);
		assertEquals(new BigDecimal("195"), sumTotal.getValue().asNumber());
		assertEquals(new BigDecimal("42"), sumRange1.getValue().asNumber());
		assertEquals(new BigDecimal("68"), sumRange2.getValue().asNumber());

		Cell anotherCell = sheet.addCell("anotherCell").setNumberValue(100);
		table.getCell(7, 10).setFormula("anotherCell / 2");
		assertEquals(new BigDecimal("244"), sumTotal.getValue().asNumber());
		assertEquals(new BigDecimal("42"), sumRange1.getValue().asNumber());
		assertEquals(new BigDecimal("117"), sumRange2.getValue().asNumber());
		anotherCell.setNumberValue(200);
		assertEquals(new BigDecimal("294"), sumTotal.getValue().asNumber());
		assertEquals(new BigDecimal("42"), sumRange1.getValue().asNumber());
		assertEquals(new BigDecimal("167"), sumRange2.getValue().asNumber());

	}

	
	public void testCircularReferenceTable1() {
		
		Table t1 = sheet.addTable("circular1#", 2, 2);
		t1.getCell(1, 2).setNumberValue(100);
		t1.getCell(2, 1).setNumberValue(200);
		t1.getCell(2, 2).setNumberValue(300);
		Table t2 = sheet.addTable("circular2#", 2, 2);
		t2.getCell(1, 2).setNumberValue(1);
		t2.getCell(2, 1).setNumberValue(2);
		t2.getCell(2, 2).setNumberValue(3);
		Cell t1r1c1 = sheet.getCell("circular1#R1C1").setFormula("SUM(circular2#)");
		assertTrue(t1r1c1.getStatus() == CellStatus.CALCULATED);
		
		Cell t1r1c2 = sheet.getCell("circular2#R1C2").setFormula("SUM(circular1#)");
		assertTrue((t1r1c2.getStatus() == CellStatus.CALCULATED) &&
				(t1r1c2.getValue() instanceof Value.Error) &&
				(t1r1c2.getValue().asErrorKind() == ErrorKind.CIRCULAR_REFERENCE));
		
	}
	
	public void testCircularReferenceTable2() {
		
		Table t1 = sheet.addTable("circular1#", 2, 2);
		t1.getCell(1, 2).setNumberValue(100);
		t1.getCell(2, 1).setNumberValue(200);
		t1.getCell(2, 2).setNumberValue(300);
		Table t2 = sheet.addTable("circular2#", 2, 2);
		t2.getCell(1, 2).setNumberValue(1);
		t2.getCell(2, 1).setNumberValue(2);
		t2.getCell(2, 2).setNumberValue(3);
		Cell t1r1c1 = sheet.getCell("circular1#R1C1").setFormula("SUM(circular2#)");
		assertTrue(t1r1c1.getStatus() == CellStatus.CALCULATED);
		
		Cell t2r1c1 = sheet.getCell("circular2#R1C1").setFormula("SUM(circular1#)");
		assertTrue((t2r1c1.getStatus() == CellStatus.CALCULATED) &&
				(t2r1c1.getValue() instanceof Value.Error) &&
				(t2r1c1.getValue().asErrorKind() == ErrorKind.CIRCULAR_REFERENCE));
		
		assertTrue((t1r1c1.getStatus() == CellStatus.CALCULATED) &&
				(t1r1c1.getValue() instanceof Value.Error) &&
				(t1r1c1.getValue().asErrorKind() == ErrorKind.CIRCULAR_REFERENCE));
	}

	/**
	 * 最初のシートでなくても、テーブルの中の式は、シート名のない参照を自分のシートから探すこと
	 */
	public void testFormulaInTableOnSecondSheet() {
		Book book = new Book("b");
		Sheet s1 = book.addSheet("s1");
		Sheet s2 = book.addSheet("s2");
		s1.addCell("x").setNumberValue(1);
		s2.addCell("x").setNumberValue(10);
		s2.addTable("t#", 1, 1);
		s2.getCell("t#R1C1").setFormula("x*2");
		assertEquals("20", s2.getCell("t#R1C1").getValueString());
	}

	/**
	 * テーブルの中の式で R1C1 と書いた参照先を変えると、再計算すること
	 */
	public void testRecalcByAddressInSameTable() {
		Book book = new Book("b");
		Sheet s = book.addSheet("s");
		s.addTable("t#", 1, 2);
		s.getCell("t#R1C1").setNumberValue(5);
		s.getCell("t#R1C2").setFormula("R1C1+1");
		s.getCell("t#R1C1").setNumberValue(7);
		assertEquals("8", s.getCell("t#R1C2").getValueString());
	}

	/**
	 * 再計算を有効にしたとき、テーブルの中の式も計算すること
	 */
	public void testRecalcEnableCalculatesTableCells() {
		Book book = new Book("b");
		Sheet s = book.addSheet("s");
		s.addTable("t#", 1, 1);
		book.recalcDisable();
		s.getCell("t#R1C1").setFormula("1+2");
		book.recalcEnable();
		assertEquals("3", s.getCell("t#R1C1").getValueString());
	}

	/**
	 * 挿入・削除での参照の書き換えが、Excel 16 で調べた結果と同じになること(DESIGN.md 3.21)
	 */
	public void testReferencesAreShiftedLikeExcel() {
		// 元の参照、3行目に1行挿入、3行目を削除、3行目から2行削除
		String[][] expected = {
				{ "R2", "R2", "R2", "R2" },
				{ "R3", "R4", null, null },
				{ "R5", "R6", "R4", "R3" },
				{ "R1:R5", "R1:R6", "R1:R4", "R1:R3" },
				{ "R3:R5", "R4:R6", "R3:R4", "R3:R3" },
				{ "R1:R2", "R1:R2", "R1:R2", "R1:R2" },
				{ "R1:R3", "R1:R4", "R1:R2", "R1:R2" },
				{ "R3:R3", "R4:R4", null, null },
				{ "R2:R3", "R2:R4", "R2:R2", "R2:R2" },
				{ "R2:R4", "R2:R5", "R2:R3", "R2:R2" },
				{ "R3:R4", "R4:R5", "R3:R3", null },
				// 「最後まで」と「すべて」。Excel には同じ書き方がないので、上の決まりから決めた
				{ "R3:Rx", "R4:Rx", "R3:Rx", "R3:Rx" },
				{ "R1:Rx", "R1:Rx", "R1:Rx", "R1:Rx" },
				{ "Rx", "Rx", "Rx", "Rx" },
		};
		for (boolean rows : new boolean[] { true, false }) {
			for (int change = 1; change <= 3; change++) {
				Sheet s = new Book("b").addSheet("s");
				Table t = s.addTable("t#", 8, 8);
				for (int i = 0; i < expected.length; i++) {
					s.addCell("c" + i).setFormula("1 + SUM( " + address(expected[i][0], rows) + ",2 )");
				}
				if (change == 1) {
					assertSame(t, rows ? t.insertRow(3) : t.insertColumn(3));
				} else {
					assertSame(t, rows ? t.deleteRow(3, change - 1) : t.deleteColumn(3, change - 1));
				}
				for (int i = 0; i < expected.length; i++) {
					Cell cell = s.getCell("c" + i);
					String address = expected[i][change];
					// 空白など、参照のほかの部分はそのまま残る
					assertEquals("=1 + SUM( " + (address == null ? "#REF!" : address(address, rows)) + ",2 )", cell.getFormula());
					if (address == null) {
						assertEquals(ErrorKind.INVALID_REFERENCE, cell.getValue().asErrorKind());
					} else {
						assertEquals("3", cell.getValueString());
					}
				}
			}
		}
		// 最後まで残っていた行がすべて消える
		Table t = sheet.addTable("t#", 3, 1);
		Cell tail = sheet.addCell("tail").setFormula("SUM(t#R3C1:RxC1)");
		t.deleteRow(3);
		assertEquals("=SUM(#REF!)", tail.getFormula());
	}

	/** R2:R5 を t#R2C1:R5C1 (行)か t#R1C2:R1C5 (列)にする */
	private static String address(String index, boolean rows) {
		return "t#" + (rows ? index.replaceAll("R([0-9x]+)", "R$1C1") : index.replaceAll("R([0-9x]+)", "R1C$1"));
	}

	/**
	 * 別のシートの式、テーブルの中の式、文字列、似た名前のテーブルを正しく見分けること
	 */
	public void testShiftedReferencesInOtherPlaces() {
		Table t = sheet.addTable("t#", 3, 2);
		sheet.addTable("tt#", 3, 2);
		Sheet other = book.addSheet("other");
		other.addTable("t#", 3, 2).getCell(1, 1).setFormula("R3C1+mySheet!t#R3C1");
		Cell own = other.addCell("own").setFormula("t#R3C1");
		t.getCell(3, 1).setNumberValue(5);
		Cell inTable = t.getCell(3, 2).setFormula("R3C1*2");
		Cell text = sheet.addCell("text").setFormula("\"t#R3C1\"&t#R3C1&mySheet!t#R3C1&tt#R3C1");
		Cell broken = t.getCell(3, 1);
		t.insertRow(2);
		assertEquals("=R3C1+mySheet!t#R4C1", other.getCell("t#R1C1").getFormula());
		assertEquals("=t#R3C1", own.getFormula());
		assertEquals("=R4C1*2", inTable.getFormula());
		assertEquals("10", inTable.getValueString());
		assertEquals("=\"t#R3C1\"&t#R4C1&mySheet!t#R4C1&tt#R3C1", text.getFormula());
		broken.setNumberValue(6);
		assertEquals("12", inTable.getValueString());
		assertEquals("6", other.getCell("t#R1C1").getValueString());
		// #REF! になった式は、そのあと何をしてもエラーのまま
		t.deleteColumn(1);
		assertEquals("=#REF!*2", inTable.getFormula());
		assertEquals("t#R4C1", inTable.getName());
		assertEquals(ErrorKind.INVALID_REFERENCE, inTable.getValue().asErrorKind());
		assertEquals("=R3C1+#REF!", other.getCell("t#R1C1").getFormula());
		inTable.setFormula(inTable.getFormula());
		assertEquals(ErrorKind.INVALID_REFERENCE, inTable.getValue().asErrorKind());
	}

	/**
	 * 表を受け取る引数が #REF! になっても、参照のエラーになること
	 */
	public void testBrokenReferenceInAreaArgument() {
		Table t = sheet.addTable("t#", 3, 2);
		Cell lookup = sheet.addCell("lookup").setFormula("VLOOKUP(1, t#R2C1:R2C2, 2, FALSE)");
		Cell caught = sheet.addCell("caught").setFormula("IFERROR(t#R2C1, 9)");
		t.deleteRow(2);
		assertEquals("=VLOOKUP(1, #REF!, 2, FALSE)", lookup.getFormula());
		assertEquals(ErrorKind.INVALID_REFERENCE, lookup.getValue().asErrorKind());
		assertEquals("9", caught.getValueString());
	}

	/**
	 * 動いたセルのエラーの元のセルの名前が、新しい名前になること。読めない式のセルも同じ
	 */
	public void testErrorOriginMovesWithRow() {
		Table t = sheet.addTable("t#", 2, 1);
		t.getCell(1, 1).setFormula("1/0");
		t.getCell(2, 1).setFormula("1+");
		sheet.addCell("copy").setFormula("t#R2C1");
		t.insertRow(1);
		assertEquals(java.util.List.of(t.getCell(2, 1), t.getCell(3, 1)), sheet.getErrorOriginCells());
		assertEquals("mySheet!t#R3C1", ((Value.Error) sheet.getCell("copy").getValue()).origin());
	}

	public void testDeleteRowAndColumnArguments() {
		Table t = sheet.addTable("t#", 3, 3);
		int[][] invalid = { { 0, 1 }, { -1, 1 }, { 4, 1 }, { 3, 2 }, { 1, 0 }, { 1, -1 }, { 1, 3 }, { 2, Integer.MAX_VALUE } };
		for (int[] arguments : invalid) {
			try {
				t.deleteRow(arguments[0], arguments[1]);
				fail();
			} catch (IllegalArgumentException e) {
				assertEquals(3, t.getRowSize());
			}
			try {
				t.deleteColumn(arguments[0], arguments[1]);
				fail();
			} catch (IllegalArgumentException e) {
				assertEquals(3, t.getColSize());
			}
		}
	}

	/**
	 * 再計算を止めている間は計算せず、再開すると正しくなること
	 */
	public void testStructureChangesWhileRecalcIsDisabled() {
		Table t = sheet.addTable("t#", 3, 1);
		t.getCell(3, 1).setNumberValue(4);
		Cell copy = sheet.addCell("copy").setFormula("t#R3C1*2");
		book.recalcDisable();
		t.deleteRow(1).insertRow(1, 4);
		t.getCell(6, 1).setNumberValue(5);
		assertEquals("8", copy.getValueString());
		book.recalcEnable();
		assertEquals("=t#R6C1*2", copy.getFormula());
		assertEquals("10", copy.getValueString());
	}

	/**
	 * 挿入・削除をでたらめに繰り返しても、どの式も最初に指していたセルを指し続けること
	 */
	public void testRandomStructureChanges() {
		java.util.Random random = new java.util.Random(49);
		for (int round = 0; round < 150; round++) {
			Sheet s = new Book("b").addSheet("s");
			int rowSize = 1 + random.nextInt(6);
			int colSize = 1 + random.nextInt(6);
			Table t = s.addTable("t#", rowSize, colSize);
			com.nissy_ki_chi.picosheet.Group group = s.addGroup("g@");
			Cell[][] cells = new Cell[rowSize][colSize];
			java.util.Set<Cell> members = new java.util.HashSet<>();
			for (int r = 0; r < rowSize; r++) {
				for (int c = 0; c < colSize; c++) {
					cells[r][c] = t.getCell(r + 1, c + 1);
					s.addCell("ref_" + r + "_" + c).setFormula("t#R" + (r + 1) + "C" + (c + 1));
					if (random.nextBoolean()) {
						group.addCell(cells[r][c]);
						members.add(cells[r][c]);
					}
				}
			}
			int r1 = random.nextInt(rowSize), r2 = r1 + random.nextInt(rowSize - r1);
			int c1 = random.nextInt(colSize), c2 = c1 + random.nextInt(colSize - c1);
			Cell range = s.addCell("range").setFormula(
					"SUM(t#R" + (r1 + 1) + "C" + (c1 + 1) + ":R" + (r2 + 1) + "C" + (c2 + 1) + ")");
			Cell all = s.addCell("all").setFormula("SUM(t#)");
			Cell grouped = s.addCell("grouped").setFormula("SUM(g@)");
			for (int step = 0; step < 6; step++) {
				int count = 1 + random.nextInt(2);
				switch (random.nextInt(4)) {
				case 0 -> t.insertRow(1 + random.nextInt(t.getRowSize()), count);
				case 1 -> t.insertColumn(1 + random.nextInt(t.getColSize()), count);
				case 2 -> {
					if (count < t.getRowSize()) t.deleteRow(1 + random.nextInt(t.getRowSize() - count + 1), count);
				}
				default -> {
					if (count < t.getColSize()) t.deleteColumn(1 + random.nextInt(t.getColSize() - count + 1), count);
				}
				}
				java.util.Set<Cell> alive = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
				alive.addAll(t.getCells());
				int allSum = 0, rangeSum = 0, groupSum = 0;
				boolean rangeRows = false, rangeCols = false;
				// 挿入・削除のあとで値を変えて、参照の登録も正しいことを確かめる
				for (int r = 0; r < rowSize; r++) {
					for (int c = 0; c < colSize; c++) {
						if (!alive.contains(cells[r][c])) continue;
						int value = random.nextInt(1000);
						cells[r][c].setNumberValue(value);
						allSum += value;
						if (members.contains(cells[r][c])) groupSum += value;
						if (r1 <= r && r <= r2 && c1 <= c && c <= c2) rangeSum += value;
						if (r1 <= r && r <= r2) rangeRows = true;
						if (c1 <= c && c <= c2) rangeCols = true;
					}
				}
				for (int r = 0; r < rowSize; r++) {
					for (int c = 0; c < colSize; c++) {
						Cell ref = s.getCell("ref_" + r + "_" + c);
						if (alive.contains(cells[r][c])) {
							assertEquals("=" + cells[r][c].getName(), ref.getFormula());
							assertEquals(cells[r][c].getValueString(), ref.getValueString());
						} else {
							assertEquals("=#REF!", ref.getFormula());
						}
					}
				}
				assertEquals(String.valueOf(allSum), all.getValueString());
				assertEquals(String.valueOf(groupSum), grouped.getValueString());
				if (rangeRows && rangeCols) {
					assertEquals(String.valueOf(rangeSum), range.getValueString());
				}
			}
		}
	}

}
