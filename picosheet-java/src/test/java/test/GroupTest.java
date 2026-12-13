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
import com.nissy_ki_chi.picosheet.Group;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Cell.CellStatus;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import junit.framework.TestCase;

public class GroupTest extends TestCase {

	Book book;
	Sheet sheet;
	Cell cell;

	public GroupTest(String name) {
		super(name);
	}

	protected void setUp() throws Exception {
		super.setUp();
		book= new Book("myBook");
		sheet = book.addSheet("mySheet");
		cell = sheet.addCell("targetCell");
	}

	protected void tearDown() throws Exception {
		super.tearDown();
	}


	public void testAddGroup() {
		sheet.addGroup("hogeGroup@");
	}

	public void testAddGroupAndCells() {
		Cell c1 = sheet.addCell("cell1").setNumberValue("123");
		Cell c2 = sheet.addCell("cell2").setNumberValue("456");

		Group group = sheet.addGroup("hogeGroup@");
		group.addCell(c1);
		try {
			group.addCell("cell2");
		} catch (ReferenceNotFoundException e) {
			fail("セル名が見つからない");
		}

	}

	/**
	 * 2つ目のシートのグループに、セル名でセルを足せる（#29）。
	 * 最初のシートに同じ名前のセルがあっても、グループのシートのセルを足す。
	 */
	public void testAddCellByNameOnSecondSheet() {
		sheet.addCell("y").setNumberValue("1");
		Sheet other = book.addSheet("other");
		Cell y = other.addCell("y").setNumberValue("10");
		other.addCell("z").setNumberValue("20");

		Group group = other.addGroup("g@").addCell("y").addCell("other!z");
		assertTrue(group.getCells().contains(y));
		assertEquals(2, group.getCells().size());

		Cell sum = other.addCell("sum").setFormula("SUM(g@)");
		assertEquals(new BigDecimal(30), sum.getValue().asNumber());

		// 別のシートの名前を付けたセルは足せない
		try {
			group.addCell("mySheet!y");
			fail();
		} catch (IllegalArgumentException e) {
			// 期待どおり
		}
		// グループのシートにないセルは見つからない
		try {
			group.addCell("targetCell");
			fail();
		} catch (ReferenceNotFoundException e) {
			// 期待どおり
		}
	}

	public void testGroupsInGroup(){
		Cell c1 = sheet.addCell("cell1").setNumberValue("123");
		Cell c2 = sheet.addCell("cell2").setNumberValue("456");

		Group hogeGroup = sheet.addGroup("hogeGroup@");
		hogeGroup.addCell(c1);
		try {
			hogeGroup.addCell("cell2");
		} catch (ReferenceNotFoundException e) {
			fail("セル名が見つからない");
		}

		Group fugaGroup = sheet.addGroup("fugaGroup@");
		Cell c3 = sheet.addCell("cell3").setNumberValue("789");
		Cell c4 = sheet.addCell("cell4").setNumberValue("321");
		fugaGroup.addCell(c1);
		fugaGroup.addCell(c3);
		fugaGroup.addCell(c4);
		assertEquals(3, fugaGroup.getCells().size());

		fugaGroup.addCells(hogeGroup.getCells());
		assertEquals(4, fugaGroup.getCells().size());



	}

	public void testFunctionWithGroup() {
		Cell c1 = sheet.addCell("cell1").setNumberValue("123");
		Cell c2 = sheet.addCell("cell2").setNumberValue("456");

		Group hogeGroup = sheet.addGroup("hogeGroup@");
		hogeGroup.addCell(c1);
		try {
			hogeGroup.addCell("cell2");
		} catch (ReferenceNotFoundException e) {
			fail("セル名が見つからない");
		}

		cell.setFormula("SUM(1,2,3)");
		cell.setFormula("SUM(hogeGroup@)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(123+456));
		cell.setFormula("SUM(hogeGroup@, cell1, 1)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(123+456+123+1));

	}
	public void testFunctionWithGroup2() throws IllegalStateException, ReferenceNotFoundException {
		sheet.addCell("a").setNumberValue("1");
		sheet.addCell("b").setNumberValue("2");
		sheet.addCell("c").setNumberValue("3");
		sheet.addCell("x").setNumberValue("4");
		sheet.addCell("y").setNumberValue("5");
		sheet.addCell("z").setNumberValue("6");

		try {
			sheet.addGroup("one@").addCell("a").addCell("b").addCell("c");
			sheet.addGroup("two@").addCell("x").addCell("y").addCell("z");
			sheet.addGroup("three@").addCells(sheet.getGroup("one@").getCells()).addCells(sheet.getGroup("two@").getCells());
		} catch(ReferenceNotFoundException e) {
			fail(e.getMessage());
		}

		sheet.addCell("calc1").setFormula("SUM(three@)");
		assertEquals(sheet.getCell("calc1").getValue().asNumber(), new BigDecimal(1+2+3+4+5+6));
	}


	public void testCircularReferenceGroup1() {

		// グループの循環参照はチェックされエラーとならなければならない。
		Cell a = sheet.addCell("a").setNumberValue("100");
		Cell b = sheet.addCell("b").setNumberValue("200");
		Cell c = sheet.addCell("c").setNumberValue("300");
		sheet.addGroup("group1@").addCell(a).addCell(b).addCell(c);

		Cell sum1 = sheet.addCell("sum1").setFormula("SUM(group1@)");
		assertTrue(sum1.getStatus() == CellStatus.CALCULATED);

		// group1@に含まれるセルaに、group1@を使った式をセット
		a.setFormula("SUM(group1@)");
		assertTrue((a.getStatus() == CellStatus.CALCULATED) &&
				(a.getValue() instanceof Value.Error) &&
				(a.getValue().asErrorKind() == ErrorKind.CIRCULAR_REFERENCE) );

	}

	public void testCircularReferenceGroup2() {

		// グループが他のグループを使った計算を行うことはOKだが、お互いを参照すると循環参照
		Cell a = sheet.addCell("a").setNumberValue("100");
		Cell b = sheet.addCell("b").setNumberValue("200");
		Cell c = sheet.addCell("c").setNumberValue("300");
		Group group1 = sheet.addGroup("group1@").addCell(a).addCell(b).addCell(c);
		Cell x = sheet.addCell("x").setNumberValue("1");
		Cell y = sheet.addCell("y").setNumberValue("2");
		Cell z = sheet.addCell("z").setNumberValue("3");
		Group group2 = sheet.addGroup("group2@").addCell(x).addCell(y).addCell(z);

		Cell d = sheet.addCell("d").setFormula("SUM(group2@)");
		group1.addCell(d);
		assertTrue((d.getStatus() == CellStatus.CALCULATED));

		Cell w = sheet.addCell("w").setFormula("SUM(group1@)");
		group2.addCell(w);
		// d,wともに循環参照エラー
		assertTrue((w.getStatus() == CellStatus.CALCULATED) &&
				(w.getValue() instanceof Value.Error) &&
				(w.getValue().asErrorKind() == ErrorKind.CIRCULAR_REFERENCE) );
		assertTrue((d.getStatus() == CellStatus.CALCULATED) &&
				(d.getValue() instanceof Value.Error) &&
				(d.getValue().asErrorKind() == ErrorKind.CIRCULAR_REFERENCE) );
		
	}

	public void testValueChanged() throws IllegalStateException, ReferenceNotFoundException {
		// グループ中の値が変更された場合、そのグループを参照しているセルの内容は再計算されなければならない
		Group group1 = sheet.addGroup("group1@")
			.addCell(sheet.addCell("cell1").setNumberValue("10"))
			.addCell(sheet.addCell("cell2").setNumberValue("20"));
		Cell calcCell = sheet.addCell("calcCell").setFormula("1+SUM(group1@)+2");
		assertEquals(sheet.getCell("calcCell").getValue().asNumber(), new BigDecimal("33"));

		sheet.getCell("cell1").setNumberValue("11");
		assertEquals(sheet.getCell("calcCell").getValue().asNumber(), new BigDecimal("34"));

		sheet.addCell("calcCell2").setFormula("10+calcCell+100");
		assertEquals(sheet.getCell("calcCell2").getValue().asNumber(), new BigDecimal("144"));

		sheet.getCell("cell1").setNumberValue("12");
		assertEquals(sheet.getCell("calcCell").getValue().asNumber(), new BigDecimal("35"));
		assertEquals(sheet.getCell("calcCell2").getValue().asNumber(), new BigDecimal("145"));

	}


	public void testMemberAdd() throws IllegalStateException, ReferenceNotFoundException {
		// グループのメンバが追加された場合、そのグループを参照しているセルの内容は再計算されなければならない
		Group group1 = sheet.addGroup("group1@")
		.addCell(sheet.addCell("cell1").setNumberValue("10"))
		.addCell(sheet.addCell("cell2").setNumberValue("20"));
		Cell calcCell = sheet.addCell("calcCell").setFormula("1+SUM(group1@)+2");
		assertEquals(sheet.getCell("calcCell").getValue().asNumber(), new BigDecimal("33"));

		group1.addCell(sheet.addCell("cell3").setNumberValue("30"));
		assertEquals(new BigDecimal("63"), sheet.getCell("calcCell").getValue().asNumber());
	}

	public void testMemberRemove() throws IllegalStateException, ReferenceNotFoundException {
		// グループのメンバが削除された場合、そのグループを参照しているセルの内容は再計算されなければならない
		Group group1 = sheet.addGroup("group1@")
		.addCell(sheet.addCell("cell1").setNumberValue("10"))
		.addCell(sheet.addCell("cell2").setNumberValue("20"))
		.addCell(sheet.addCell("cell3").setNumberValue("30"));
		Cell calcCell = sheet.addCell("calcCell").setFormula("1+SUM(group1@)+2");
		assertEquals(sheet.getCell("calcCell").getValue().asNumber(), new BigDecimal("63"));

		group1.removeCell("cell1");
		assertEquals(new BigDecimal("53"), sheet.getCell("calcCell").getValue().asNumber());
		group1.removeCell(sheet.getCell("cell2"));
		assertEquals(new BigDecimal("33"), sheet.getCell("calcCell").getValue().asNumber());

	}

	public void testEmptyMember() throws IllegalStateException, ReferenceNotFoundException {
		// グループのメンバが空であった場合でも、そのグループを参照しているセルの内容は再計算されなければならない
		Group group1 = sheet.addGroup("group1@")
		.addCell(sheet.addCell("cell1").setNumberValue("10"))
		.addCell(sheet.addCell("cell2").setNumberValue("20"));
		Cell calcCell = sheet.addCell("calcCell").setFormula("1+SUM(group1@)+2");
		assertEquals(new BigDecimal("33"), sheet.getCell("calcCell").getValue().asNumber());

		group1.removeCell("cell1");
		assertEquals(new BigDecimal("23"), sheet.getCell("calcCell").getValue().asNumber());
		group1.removeCell(sheet.getCell("cell2"));
		assertEquals(new BigDecimal("3"), sheet.getCell("calcCell").getValue().asNumber());

	}

	public void testMemberFirstOne() throws IllegalStateException, ReferenceNotFoundException {
		// グループのメンバが空の状態から最初の1個が追加された場合、そのグループを参照しているセルの内容は再計算されなければならない
		Group group1 = sheet.addGroup("group1@");
		Cell calcCell = sheet.addCell("calcCell").setFormula("1+SUM(group1@)+2");
		assertEquals(new BigDecimal("3"), sheet.getCell("calcCell").getValue().asNumber());

		sheet.getGroup("group1@").addCell(sheet.addCell("cell1").setNumberValue("10"));
		assertEquals(new BigDecimal("13"), sheet.getCell("calcCell").getValue().asNumber());

	}

	public void testMemberLastOneToEmpty() throws IllegalStateException, ReferenceNotFoundException {
		// グループのメンバが最初の1個から空になった場合でも、そのグループを参照しているセルの内容は再計算されなければならない
		sheet.addGroup("group1@").addCell(sheet.addCell("cell1").setNumberValue("10"));
		assertTrue(sheet.addCell("calcCell").getValue() instanceof Value.Empty);

		Cell calcCell = sheet.getCell("calcCell").setFormula("1+SUM(group1@)+2");
		assertEquals(new BigDecimal("13"), sheet.addCell("calcCell").getValue().asNumber());
		sheet.getGroup("group1@").removeCell("cell1");
		assertEquals(new BigDecimal("3"), sheet.getCell("calcCell").getValue().asNumber());
		// ちなみに、グループのメンバからはずされたセルは元のまま存在していなければならない
		assertEquals(new BigDecimal("10"), sheet.getCell("cell1").getValue().asNumber());
	}


	public void testNonexistenceGroup() {
		// グループが存在しない場合、そのグループを参照しているセルは参照エラーの状態になる
		Cell calcCell = sheet.addCell("calcCell").setFormula("1+SUM(group1@)+2");
		assertEquals(Cell.CellStatus.CALCULATED, calcCell.getStatus());
		assertTrue(calcCell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_REFERENCE, calcCell.getValue().asErrorKind());

	}

	public void testNonexistenceToExistence() throws IllegalStateException, ReferenceNotFoundException {
		// グループが追加された場合、そのグループを参照しているセルは参照エラーの状態から正常になる
		Cell calcCell = sheet.addCell("calcCell").setFormula("1+SUM(group1@)+2");
		assertEquals(Cell.CellStatus.CALCULATED, calcCell.getStatus());
		assertTrue(calcCell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_REFERENCE, calcCell.getValue().asErrorKind());

		sheet.addGroup("group1@");
		assertEquals(new BigDecimal("3"), sheet.getCell("calcCell").getValue().asNumber());
	}


	public void testExictenceToNonExistence() throws IllegalStateException, ReferenceNotFoundException {
		// グループが削除された場合、そのグループを参照しているセルは正常から参照エラーになる
		Group group1 = sheet.addGroup("group1@");
		Cell calcCell = sheet.addCell("calcCell").setFormula("1+SUM(group1@)+2");
		assertEquals(sheet.getCell("calcCell").getValue().asNumber(), new BigDecimal("3"));

		sheet.deleteGroup(group1);
		assertTrue(calcCell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_REFERENCE, calcCell.getValue().asErrorKind());
	}

	public void testAddAnothorCellToError() {
		// グループに、このグループが属するシートのセル以外のセルを含めようとした場合、エラーとならなければならない
		Cell cell = sheet.addCell("cell1");
		Cell anotherCell = book.addSheet("anotherSheet").addCell("anotherCell");
		Group group1 = sheet.addGroup("group1@");
		group1.addCell(cell);
		try {
			group1.addCell(anotherCell);
		} catch (Exception e) {
			//OK
			return;
		}
		fail("エラーになっていない");

	}


}
