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
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import junit.framework.TestCase;

public class FunctionTest extends TestCase {

	Book book;
	Sheet sheet;
	Cell cell;

	protected void setUp() throws Exception {
		super.setUp();
		book= new Book("myBook");
		sheet = book.addSheet("mySheet");
		cell = sheet.addCell("targetCell");
	}

	public void testNonexistenceFunction() {
		cell.setFormula("nonexistence(1,2,3");
		assertEquals(Cell.CellStatus.CALCULATED, cell.getStatus());
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
	}

	/**
	 * COUNT・COUNTA はエラーを受け取るが、自分自身を参照すれば循環参照のエラーになる
	 */
	public void testCountCircularReference() {
		for (String name : new String[] { "COUNT", "COUNTA" }) {
			cell.setFormula(name + "(targetCell)");
			assertEquals(name, ErrorKind.CIRCULAR_REFERENCE, cell.getValue().asErrorKind());
		}
	}

	/**
	 * グループの日時の最大を、日時のまま比べて使える。シートの丸め方は ROUND に影響しない
	 */
	public void testNewFunctionsOnSheet() {
		sheet.addCell("d1").setDateValue(LocalDate.of(2026, 5, 1));
		sheet.addCell("d2").setDateValue(LocalDate.of(2026, 7, 1));
		sheet.addGroup("dates@").addCell("d1");
		sheet.getGroup("dates@").addCell("d2");
		cell.setFormula("MAX(dates@)");
		assertEquals("2026-07-01T00:00:00.000", cell.getValueString());
		cell.setFormula("MAX(dates@)=d2");
		assertTrue(cell.getValue().asBoolean());
		sheet.setMathContext(new MathContext(16, RoundingMode.DOWN));
		cell.setFormula("ROUND(1250,-2)");
		assertEquals("1300", cell.getValueString());
		// 後から値を変えると再計算される
		cell.setFormula("COUNT(dates@)");
		assertEquals("2", cell.getValueString());
		sheet.getCell("d2").setValue("");
		assertEquals("1", cell.getValueString());
	}

	/**
	 * 空のセルを参照するだけの式は空のまま(Excel では 0)。日付の計算の結果は日時になる
	 */
	public void testBlankAndDateOnSheet() {
		sheet.addCell("a");
		sheet.addCell("b").setFormula("a");
		cell.setFormula("ISBLANK(b)");
		assertTrue(cell.getValue().asBoolean());
		sheet.getCell("a").setValue("2026-01-15");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("EOMONTH(b,1)");
		assertEquals("2026-02-28T00:00:00.000", cell.getValueString());
	}

	public void testFunctionNameCharacterCase() {
		cell.setFormula("SUM(1, 2, 3)");
		assertEquals(new BigDecimal(1 + 2 + 3), cell.getValue().asNumber());
		cell.setFormula("SUM(1, 2, 3)");
		assertEquals(new BigDecimal(1 + 2 + 3), cell.getValue().asNumber());
		cell.setFormula("SUM(1, 2, 3)");
		assertEquals(new BigDecimal(1 + 2 + 3), cell.getValue().asNumber());

	}

	public void testFunctionInFunction() {
		cell.setFormula("SUM(SUM(1,1,1), 2, 3)");
		assertEquals(new BigDecimal("8"), cell.getValue().asNumber());
		cell.setFormula("SUM(2,SUM(1,1,1), 3)");
		assertEquals(new BigDecimal("8"), cell.getValue().asNumber());
		cell.setFormula("SUM(2, 3, SUM(1,1,1))");
		assertEquals(new BigDecimal("8"), cell.getValue().asNumber());

		// SUM() は引数の個数が合わないので #VALUE!。引数のエラーは外側の SUM の結果になる
		cell.setFormula("SUM(SUM(), 2, 3)");
		assertEquals(ErrorKind.WRONG_VALUE, cell.getValue().asErrorKind());
		cell.setFormula("SUM(2, SUM(), 3)");
		assertEquals(ErrorKind.WRONG_VALUE, cell.getValue().asErrorKind());
		cell.setFormula("SUM(2, 3, SUM())");
		assertEquals(ErrorKind.WRONG_VALUE, cell.getValue().asErrorKind());

		cell.setFormula("SUM(SUM(SUM(1),SUM(1,2,3),SUM(1,2,3)), 2, 3)");
		assertEquals(new BigDecimal("18"), cell.getValue().asNumber());
		cell.setFormula("(SUM(SUM((SUM(1)),((SUM((1),2,3))),SUM(1,2,3)), 2, 3))");
		assertEquals(new BigDecimal("18"), cell.getValue().asNumber());
		cell.setFormula("( SUM(SUM(  ( SUM( 1	 )	 ) ,(	  ( 	SUM( ( 	1),	2 	 ,3))	),SUM( 1 , 2  , 3 ) 	) , 2 , 3) )    ");
		assertEquals(new BigDecimal("18"), cell.getValue().asNumber());

	}

	public void testBadArgument() {
		cell.setFormula("SUM(,)");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("SUM(,,,)");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("SUM(,");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("SUM(,()");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("SUM(,3)");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("SUM(+,+)");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());

	}

	public void testSum() {
		cell.setFormula("SUM(1, 2, 3)");
		assertEquals(new BigDecimal(1 + 2 + 3), cell.getValue().asNumber());
	}

	public void testSumByReference() {
		sheet.addCell("ref1").setNumberValue(100);
		sheet.addCell("ref2").setNumberValue(200);
		sheet.addCell("ref3").setFormula("ref2");
		sheet.addCell("formula").setFormula("SUM(ref1, ref3)");
		assertEquals(new BigDecimal(300), sheet.getCell("formula").getValue().asNumber());
	}


	public void testAverage() {
		cell.setFormula("AVERAGE(2, 4, 10, 4)");
		assertEquals(new BigDecimal(5), cell.getValue().asNumber());
	}

	public void testAverageByReference() {
		sheet.addCell("ref1").setNumberValue(100);
		sheet.addCell("ref2").setNumberValue(200);
		sheet.addCell("ref3").setFormula("ref2");
		sheet.addCell("formula").setFormula("AVERAGE(ref1, ref3)");
		assertEquals(new BigDecimal(150), sheet.getCell("formula").getValue().asNumber());
	}

	public void testABS() {
		cell.setFormula("ABS(10)");
		assertEquals(new BigDecimal("10"), cell.getValue().asNumber());
		cell.setFormula("ABS(-10)");
		assertEquals(new BigDecimal("10"), cell.getValue().asNumber());
		cell.setFormula("ABS(0.00001)");
		assertEquals(new BigDecimal("0.00001"), cell.getValue().asNumber());
		cell.setFormula("ABS(-0.00001)");
		assertEquals(new BigDecimal("0.00001"), cell.getValue().asNumber());
		cell.setFormula("ABS(10-100)");
		assertEquals(new BigDecimal("90"), cell.getValue().asNumber());
	}

	public void testMOD() {
		cell.setFormula("MOD(10, 3)");
		assertEquals(new BigDecimal("1"), cell.getValue().asNumber());
		cell.setFormula("MOD(10, -3)");
		assertEquals(new BigDecimal("-2"), cell.getValue().asNumber());
	}


	public void testINT() {
		cell.setFormula("INT(1.3)");
		assertEquals(new BigDecimal("1"), cell.getValue().asNumber());
		cell.setFormula("INT(-1.3)");
		assertEquals(new BigDecimal("-2"), cell.getValue().asNumber());
	}

	public void testIF() {
		cell.setFormula("IF(true, 10, 20)");
		assertEquals(new BigDecimal("10"), cell.getValue().asNumber());
		cell.setFormula("IF(false, 10, 20)");
		assertEquals(new BigDecimal("20"), cell.getValue().asNumber());

		cell.setFormula("IF(true = true, 10, 20)");
		assertEquals(new BigDecimal("10"), cell.getValue().asNumber());
		cell.setFormula("IF(true <> true, 10, 20)");
		assertEquals(new BigDecimal("20"), cell.getValue().asNumber());

		Cell c1 = sheet.addCell("cell1").setNumberValue(100);
		Cell c2 = sheet.addCell("cell2").setFormula("cell1 < 150");
		cell.setFormula("IF(cell2, 10, 20)");
		assertEquals(new BigDecimal("10"), cell.getValue().asNumber());
		c1.setNumberValue(200);
		cell.setFormula("IF(cell2, 10, 20)");
		assertEquals(new BigDecimal("20"), cell.getValue().asNumber());

		cell.setFormula("IF(cell2, \"small\", \"large\")");
		assertEquals("large", cell.getValueString());

	}

	public void testAND() {
		cell.setFormula("AND(true)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("AND(true,true)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("AND(true,true,true,true,true,true)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("AND(false)");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("AND(false,false)");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("AND(false,false,false,false,false)");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("AND(true,false)");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("AND(false,true)");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("AND(true,false,true)");
		assertFalse(cell.getValue().asBoolean());

		cell.setFormula("AND(10=10,1<5,-4<>4)");
		assertTrue(cell.getValue().asBoolean());

		// 数値は0以外なら TRUE として扱う(Excel と同じ)
		cell.setFormula("AND(123)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("AND(1)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("AND(0)");
		assertFalse(cell.getValue().asBoolean());
	}

	public void testOR() {
		cell.setFormula("OR(true)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("OR(true,true)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("OR(true,true,true,true,true,true)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("OR(false)");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("OR(false,false)");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("OR(false,false,false,false,false)");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("OR(true,false)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("OR(false,true)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("OR(true,false,true)");
		assertTrue(cell.getValue().asBoolean());

		cell.setFormula("OR(10=10,1>5,-4=4)");
		assertTrue(cell.getValue().asBoolean());

		// 数値は0以外なら TRUE として扱う(Excel と同じ)
		cell.setFormula("OR(123)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("OR(1)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("OR(0)");
		assertFalse(cell.getValue().asBoolean());
	}

	public void testNOT() {
		cell.setFormula("NOT(true)");
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("NOT(false)");
		assertTrue(cell.getValue().asBoolean());
	}

}
