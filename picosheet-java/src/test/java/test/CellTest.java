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
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import junit.framework.TestCase;

public class CellTest extends TestCase {

	Book book;
	Sheet sheet;
	Cell cell;

	public CellTest(String name) {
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

	/**
	 * セル作成時のテスト(主にセル名のテスト)
	 * @throws Exception
	 */
	public void testCell() throws Exception {
		sheet.addCell("newcell");
		sheet.addCell("NEWCELL");
		sheet.addCell("newCell");
		sheet.addCell("newCell123");
		sheet.addCell("a");
		sheet.addCell("_newcell");
		sheet.addCell("_newcell_");
		sheet.addCell("_________________newcell");
		sheet.addCell("new_cell_name_with_underscore");
		sheet.addCell("very_long_cell_name_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
		try {
			sheet.addCell("");
			fail("空文字のセル名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			sheet.addCell("new cell");
			fail("中にスペースを含むセル名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			sheet.addCell("new	cell");
			fail("中にタブを含むセル名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			sheet.addCell(" newcell ");
			fail("前後にスペースを含むセル名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			sheet.addCell("	newcell	");
			fail("前後にタブを含むセル名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			sheet.addCell("日本語");
			fail("日本語のセル名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			sheet.addCell("1122");
			fail("数字のみのセル名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			sheet.addCell("1abc");
			fail("先頭文字が数字のセル名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			sheet.addCell("=abc");
			fail("先頭文字が記号のセル名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
	}

	public void testGetFormula() throws Exception {
		cell.setFormula("1+1");
		assertEquals("=1+1", cell.getFormula());

		cell.setValue("=1+1");
		assertEquals("=1+1", cell.getFormula());

		cell.setValue("=1+1*");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals("=1+1*", cell.getFormula());
		cell.setValue("=1+1-nonexistenceref");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals("=1+1-nonexistenceref", cell.getFormula());

		cell.setNumberValue(123);
		assertEquals(null, cell.getFormula());
	}

	public void testGetName() {
		assertEquals("targetCell", cell.getName());
		assertEquals("mySheet!targetCell", cell.getFullyQualifiedName());
	}


	public void testGetSheet() {
		assertEquals(cell.getSheet(), sheet);
	}

	/**
	 * ISO 8601 の決まった形だけを日時として読み、いつも同じ形で書く(DESIGN.md 3.12)
	 */
	public void testGetDate() {
		cell.setValue("2014-01-01T12:34:56.123");
		assertEquals(LocalDateTime.of(2014, 1, 1, 12, 34, 56, 123_000_000), cell.getValue().asDateTime());
		assertEquals("2014-01-01T12:34:56.123", cell.getValueString());
		// 省略した部分は、月初・0時・0分・0秒・.000 で補う
		assertDateTime("2014-01-01T12:34:56", "2014-01-01T12:34:56.000");
		assertDateTime("2014-01-01T12:34", "2014-01-01T12:34:00.000");
		assertDateTime("2014-01-01T12", "2014-01-01T12:00:00.000");
		assertDateTime("2014-01-01", "2014-01-01T00:00:00.000");
		assertDateTime("2014-01", "2014-01-01T00:00:00.000");
		// 秒の小数は1～3桁
		assertDateTime("2014-01-01T12:34:56.5", "2014-01-01T12:34:56.500");
		assertDateTime("2014-01-01T12:34:56.05", "2014-01-01T12:34:56.050");
		// T の代わりに半角の空白1個
		assertDateTime("2014-01-01 12:34:56.123", "2014-01-01T12:34:56.123");
		assertDateTime("1953-01-01 22:32:42.456", "1953-01-01T22:32:42.456");
		assertDateTime("0000-01-01", "0000-01-01T00:00:00.000");
		assertDateTime("9999-12-31T23:59:59.999", "9999-12-31T23:59:59.999");
		// 閏日
		assertDateTime("2024-02-29", "2024-02-29T00:00:00.000");

		// 日時として読まない形は文字列になる
		assertText("2014/01/01");
		assertText("2014/01/01 12:34:56");
		assertText("05-10");
		assertText("12:34");
		assertText("12:34:56.123");
		assertText("2014-1-1");
		assertText("20140101T123456");
		assertText("2014-01-01T12:34:56Z");
		assertText("2014-01-01T12:34:56+09:00");
		assertText("2014-01-01T12:34:56.1234");
		assertText("2014-01-01T24:00");
		assertText("2014-02-30");
		assertText("2023-02-29");
		assertText("2014-13-01");
		assertText("2014-01-01	12:34");
		assertText("2014-01-01　12:34");
		assertText("2014-01-01  12:34");
		assertText(" 2014-01-01");
		assertText("2014-01-01 ");
		assertText("2014-W01-1");
		assertText("2014-001");
		// 年だけは数値
		cell.setValue("2014");
		assertEquals(new BigDecimal("2014"), cell.getValue().asNumber());
	}

	private void assertDateTime(String input, String expected) {
		cell.setValue(input);
		assertTrue(input, cell.getValue() instanceof Value.DateTime);
		assertEquals(input, expected, cell.getValueString());
		assertEquals(input, CellType.DATE, cell.getCellType());
	}

	private void assertText(String input) {
		cell.setValue(input);
		assertEquals(input, new Value.Text(input), cell.getValue());
	}

	public void testGetValue() {
		cell.setNumberValue(1234);
		assertEquals(cell.getValue(), new Value.Numeric(new BigDecimal("1234")));
	}

	public void testGetValueString() {
		cell.setNumberValue(1234);
		assertEquals(cell.getValueString(), "1234");
		cell.setNumberValue(new BigDecimal("1234.567"));
		assertEquals(cell.getValueString(), "1234.567");
		cell.setFormula("1+2+3");
		assertEquals(cell.getValueString(), "6");
	}

	public void testCompareEqual() {
		cell.setNumberValue(1);
		assertEquals(cell.getValue(), new Value.Numeric(new BigDecimal("1")));
		cell.setNumberValue(12345677890L);
		assertEquals(cell.getValue(), new Value.Numeric(new BigDecimal("12345677890")));
		cell.setNumberValue(new BigDecimal("1234.56789"));
		assertEquals(cell.getValue(), new Value.Numeric(new BigDecimal("1234.56789")));
		cell.setTextValue("abcdefgABCDEFG");
		assertEquals(cell.getValue(), new Value.Text("abcdefgABCDEFG"));

		sheet.addCell("emptyCell1");
		try {
			assertEquals(sheet.getCell("emptyCell1").getValue(), new Value.Empty());
		} catch (ReferenceNotFoundException e1) {
			fail();
		}
		sheet.addCell("emptyCell2");
		try {
			assertEquals(sheet.getCell("emptyCell1").getValue(), sheet.getCell("emptyCell2").getValue());
		} catch (ReferenceNotFoundException e) {
			fail();
		}
	}

	public void testSetNumberValue() {
		cell.setNumberValue(10);
		assertEquals(cell.getValue().asNumber(), new BigDecimal("10"));
		cell.setNumberValue(100000000000L);
		assertEquals(cell.getValue().asNumber(), new BigDecimal("100000000000"));
		cell.setNumberValue(-10);
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-10"));
		cell.setNumberValue(-100000000000L);
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-100000000000"));
		cell.setNumberValue(new BigDecimal("0.1"));
		assertEquals(cell.getValue().asNumber(), new BigDecimal("0.1"));
		cell.setNumberValue(new BigDecimal("-0.1"));
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-0.1"));
		cell.setNumberValue(new BigDecimal("0.000000000001"));
		assertEquals(cell.getValue().asNumber(), new BigDecimal("0.000000000001"));
		cell.setNumberValue(new BigDecimal("-0.000000000001"));
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-0.000000000001"));
	}

	/**
	 * double はBigDecimal.valueOf で変換する。NaN と無限大は入れられない(DESIGN.md 3.17)
	 */
	public void testSetNumberValueDouble() {
		cell.setNumberValue(0.1);
		assertEquals(new BigDecimal("0.1"), cell.getValue().asNumber());
		cell.setNumberValue(-2.5);
		assertEquals(new BigDecimal("-2.5"), cell.getValue().asNumber());
		cell.setNumberValue(0.1f);
		assertEquals(CellType.NUMBER, cell.getCellType());

		for (double d : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
			try {
				cell.setNumberValue(d);
				fail();
			} catch (IllegalArgumentException e) {
				// 期待どおり
			}
		}
		// 例外のときは、セルを変えない
		cell.setNumberValue(1);
		try {
			cell.setNumberValue(Double.NaN);
			fail();
		} catch (IllegalArgumentException e) {
			assertEquals(BigDecimal.ONE, cell.getValue().asNumber());
		}
		try {
			cell.setNumberValue((BigDecimal) null);
			fail();
		} catch (NullPointerException e) {
			assertEquals(BigDecimal.ONE, cell.getValue().asNumber());
		}
	}

	/**
	 * 入れた数値は、シートの MathContext の桁数に丸める
	 */
	public void testSetNumberValueRounds() {
		cell.setNumberValue(new BigDecimal("1234567890123456789"));
		assertEquals(new BigDecimal("1.234567890123457E+18"), cell.getValue().asNumber());
		cell.setNumberValue(Long.MAX_VALUE);
		assertEquals(new BigDecimal("9.223372036854776E+18"), cell.getValue().asNumber());
	}

	/**
	 * 数値として読めない文字列は、文字列になる
	 */
	public void testSetValueNotNumber() {
		cell.setValue("1.2.");
		assertEquals(new Value.Text("1.2."), cell.getValue());
		cell.setValue("1..2");
		assertEquals(new Value.Text("1..2"), cell.getValue());
	}

	/**
	 * setValue(String) は TRUE・FALSE を真偽値として読む。大文字と小文字は区別しない(DESIGN.md 3.17)
	 */
	public void testSetValueBoolean() {
		cell.setValue("TRUE");
		assertEquals(new Value.Bool(true), cell.getValue());
		assertEquals(CellType.BOOLEAN, cell.getCellType());
		cell.setValue("false");
		assertEquals(new Value.Bool(false), cell.getValue());
		cell.setValue("True");
		assertEquals(new Value.Bool(true), cell.getValue());
		// 前後に空白があるものや、ほかの文字が付いたものは文字列
		cell.setValue(" TRUE");
		assertEquals(new Value.Text(" TRUE"), cell.getValue());
		cell.setValue("TRUE1");
		assertEquals(new Value.Text("TRUE1"), cell.getValue());
		cell.setValue("yes");
		assertEquals(new Value.Text("yes"), cell.getValue());
	}

	public void testSetTextValue() {
		cell.setTextValue("abcde");
		assertEquals(cell.getValue().asText(), "abcde");
	}

	public void testSetBooleanValue() {
		cell.setBooleanValue(true);
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		assertEquals("true", cell.getValueString());
		cell.setBooleanValue(false);
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		assertEquals("false", cell.getValueString());

	}

	public void testSetDateValue() {
		cell.setDateValue(LocalDate.of(2026, 5, 10));
		assertEquals(LocalDateTime.of(2026, 5, 10, 0, 0), cell.getValue().asDateTime());
		assertEquals("2026-05-10T00:00:00.000", cell.getValueString());
		assertEquals(CellType.DATE, cell.getCellType());

		// ミリ秒より細かい部分は切り捨てる
		cell.setDateTimeValue(LocalDateTime.of(2026, 5, 10, 3, 14, 4, 123_456_789));
		assertEquals(LocalDateTime.of(2026, 5, 10, 3, 14, 4, 123_000_000), cell.getValue().asDateTime());
		assertEquals("2026-05-10T03:14:04.123", cell.getValueString());

		// 範囲の外は例外。セルの値は変わらない
		try {
			cell.setDateTimeValue(LocalDateTime.of(10000, 1, 1, 0, 0));
			fail();
		} catch (IllegalArgumentException e) {
			// OK
		}
		try {
			cell.setDateValue(LocalDate.of(-1, 12, 31));
			fail();
		} catch (IllegalArgumentException e) {
			// OK
		}
		assertEquals("2026-05-10T03:14:04.123", cell.getValueString());
	}

	public void testDateTimeValueRejectsInvalid() {
		try {
			new Value.DateTime(LocalDateTime.of(2026, 5, 10, 0, 0, 0, 1));
			fail();
		} catch (IllegalArgumentException e) {
			// OK
		}
		try {
			new Value.DateTime(LocalDateTime.of(10000, 1, 1, 0, 0));
			fail();
		} catch (IllegalArgumentException e) {
			// OK
		}
	}

	/**
	 * セルを空にすると、参照しているセルを再計算すること(#46)
	 */
	public void testEmptyValueRecalculates() {
		Cell x = sheet.addCell("emptyX").setNumberValue(5);
		Cell y = sheet.addCell("emptyY").setFormula("emptyX+1");
		assertEquals("6", y.getValueString());
		x.setEmptyValue();
		assertEquals(Cell.CellType.EMPTY, x.getCellType());
		assertEquals("1", y.getValueString());

		for (String empty : new String[] { "", null }) {
			x.setNumberValue(5);
			x.setValue(empty);
			assertEquals(Cell.CellType.EMPTY, x.getCellType());
			assertTrue(x.getValue() instanceof Value.Empty);
			assertEquals("1", y.getValueString());
		}
	}

	/**
	 * 式のセルを空にすると、前の参照先を変えても空のままであること(#46)
	 */
	public void testEmptyValueOnFormulaCell() {
		Cell x = sheet.addCell("emptyX").setNumberValue(5);
		Cell y = sheet.addCell("emptyY").setFormula("emptyX+1");
		Cell z = sheet.addCell("emptyZ").setFormula("emptyY+10");
		y.setEmptyValue();
		assertNull(y.getFormula());
		assertEquals("10", z.getValueString());
		x.setNumberValue(7);
		assertTrue(y.getValue() instanceof Value.Empty);
		assertEquals("10", z.getValueString());
	}

	/**
	 * 中身が同じでも、別のセルとは等しくないこと。名前を変えてもハッシュ値が変わらないこと(#36)
	 */
	public void testEquals() {
		Cell c1 = sheet.addCell("compareCell1").setNumberValue(1);
		Cell c2 = sheet.addCell("compareCell2").setNumberValue(1);
		assertTrue(c1.equals(c1));
		assertFalse(c1.equals(c2));

		int hash = c1.hashCode();
		sheet.renameCell("compareCell1", "renamedCell");
		assertEquals(hash, c1.hashCode());
	}

	public void testCompare() {
		Cell c1 = sheet.addCell("compareCell1");
		Cell c2 = sheet.addCell("compareCell2");

		assertEquals(0, c1.compareTo(c1));
		assertEquals(-1, c1.compareTo(c2));
		assertEquals(1, c2.compareTo(c1));
	}

	public void testSetValue() {

		Cell c1 = sheet.addCell("c1");
		Cell c2 = sheet.addCell("c2");
		c1.setValue("");
		assertEquals(CellType.EMPTY, c1.getCellType());
		c1.setValue("123");
		assertEquals(CellType.NUMBER, c1.getCellType());
		c1.setValue("-123");
		assertEquals(CellType.NUMBER, c1.getCellType());
		c1.setValue("123.456");
		assertEquals(CellType.NUMBER, c1.getCellType());
		c1.setValue(".000234");
		assertEquals(CellType.NUMBER, c1.getCellType());

		c1.setValue("=1+2");
		assertEquals(CellType.FORMULA, c1.getCellType());
		assertTrue(c1.getValue() instanceof Value.Numeric);
		c1.setValue("=0+0");
		assertEquals(CellType.FORMULA, c1.getCellType());
		assertTrue(c1.getValue() instanceof Value.Numeric);
		c1.setValue("=1+*/1");
		assertEquals(CellType.FORMULA, c1.getCellType());
		assertTrue(c1.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, c1.getValue().asErrorKind());
		c1.setValue("=1+1+");
		assertEquals(CellType.FORMULA, c1.getCellType());
		assertTrue(c1.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, c1.getValue().asErrorKind());
		c1.setValue("=1+1(");
		assertEquals(CellType.FORMULA, c1.getCellType());
		assertTrue(c1.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, c1.getValue().asErrorKind());

		c1.setValue("=c1+1");
		assertEquals(CellType.FORMULA, c1.getCellType());
		assertTrue(c1.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.CIRCULAR_REFERENCE, c1.getValue().asErrorKind());
		c1.setValue("=c2+1");
		assertEquals(CellType.FORMULA, c1.getCellType());
		assertTrue(c1.getValue() instanceof Value.Numeric);
		c1.setValue("=nonexistenceCell+1");
		assertEquals(CellType.FORMULA, c1.getCellType());
		assertTrue(c1.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_REFERENCE, c1.getValue().asErrorKind());

		c1.setValue("abcde");
		assertEquals(CellType.STRING, c1.getCellType());
		c1.setValue("あいうえお");
		assertEquals(CellType.STRING, c1.getCellType());

		c1.setValue("2014-01-01T12:34:56.123");
		assertEquals(CellType.DATE, c1.getCellType());
		c1.setValue("2014-01-01 12:34");
		assertEquals(CellType.DATE, c1.getCellType());
		c1.setValue("2014/01/01");
		assertEquals(CellType.STRING, c1.getCellType());
		c1.setValue("12:34");
		assertEquals(CellType.STRING, c1.getCellType());

	}

	public void testLabel() {
		Cell c1 = sheet.addCell("c1");
		assertEquals("", c1.getLabel());

		c1.setLabel("");
		assertEquals("", c1.getLabel());
		c1.setLabel("abcde");
		assertEquals("abcde", c1.getLabel());
		c1.setLabel("ラベルには日本語なども使用可能!?/ <>_+-*/^\"");
		assertEquals("ラベルには日本語なども使用可能!?/ <>_+-*/^\"", c1.getLabel());

		Cell c2 = sheet.addCell("c2");
		assertEquals("", c2.getLabel());

		c2.setLabel("c2's new label");
		assertEquals("c2's new label", c2.getLabel());
		assertEquals("ラベルには日本語なども使用可能!?/ <>_+-*/^\"", c1.getLabel());
	}

	public void testCreateUndefinedReferenceCells() {
		Cell cell = sheet.addCell("formulaCell").setFormula("ref1+ref2");
		cell.createUndefinedReferenceCells();
		assertTrue(sheet.cellExists("ref1"));
		assertTrue(sheet.cellExists("ref2"));

		cell.setFormula("ref1+ref2+ref3");
		cell.createUndefinedReferenceCells();
		assertTrue(sheet.cellExists("ref1"));
		assertTrue(sheet.cellExists("ref2"));
		assertTrue(sheet.cellExists("ref3"));

		cell.setFormula("newSheet!refA+newSheet!refB+newSheet!refC");
		Sheet newSheet = book.addSheet("newSheet");
		cell.createUndefinedReferenceCells();
		assertTrue(newSheet.cellExists("refA"));
		assertTrue(newSheet.cellExists("refB"));
		assertTrue(newSheet.cellExists("refC"));

		cell.setFormula("nonExistenceSheet!cell1");
		try {
			cell.createUndefinedReferenceCells();
		} catch (ReferenceNotFoundException e) {
			// OK
			return;
		} catch (Exception e) {
			// NG
			fail();
		}
		// NG
		fail();
	}


}
