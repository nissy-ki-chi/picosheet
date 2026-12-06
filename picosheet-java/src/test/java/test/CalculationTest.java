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

import com.nissy_ki_chi.picosheet.core.Book;
import com.nissy_ki_chi.picosheet.core.Cell;
import com.nissy_ki_chi.picosheet.core.FormulaException;
import com.nissy_ki_chi.picosheet.core.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.core.Sheet;
import com.nissy_ki_chi.picosheet.core.Table;
import com.nissy_ki_chi.picosheet.core.Cell.CellStatus;
import com.nissy_ki_chi.picosheet.core.Value;
import com.nissy_ki_chi.picosheet.core.Value.ErrorKind;

import junit.framework.TestCase;

public class CalculationTest extends TestCase {


	Book book;
	Sheet sheet;
	Cell cell;

	public CalculationTest(String name) {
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

	public void testBadFormula() throws FormulaException {

		// 正しい式…値のタイプはErrorではない
		cell.setFormula("1");
		assertFalse(cell.getValue() instanceof Value.Error);
		cell.setFormula("1.234");
		assertFalse(cell.getValue() instanceof Value.Error);
		cell.setFormula(".00000001");
		assertFalse(cell.getValue() instanceof Value.Error);
		cell.setFormula(" 1   +   2    ");
		assertFalse(cell.getValue() instanceof Value.Error);
		cell.setFormula("1*+2");
		assertFalse(cell.getValue() instanceof Value.Error);
		cell.setFormula("1/-2");
		assertFalse(cell.getValue() instanceof Value.Error);
		cell.setFormula("1+(2*3)+4");
		assertFalse(cell.getValue() instanceof Value.Error);
		cell.setFormula("1+(2*(3+4))*5");
		assertFalse(cell.getValue() instanceof Value.Error);

		// 不正な式…値のタイプはError、エラーのタイプはINVALID_FORMULA
		cell.setFormula("1 2");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1.1 2.2");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula(".1 .2");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);

		cell.setFormula("1+*2");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1+/2");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1**2");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1+2,");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("(1+1");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1+1)");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1+1(");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula(")1+1");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);

		cell.setFormula("1たす1");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1plus1)");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);

		cell.setFormula("+");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("-");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("*");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("/");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("^");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("++");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("--");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("**");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("//");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);

		cell.setFormula("1+");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1-");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1*");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1/");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1+1+");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1+1-");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1+1*");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);
		cell.setFormula("1+1/");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(cell.getValue().asErrorKind(), ErrorKind.INVALID_FORMULA);

	}

	public void testBadFormula2() {
		// 括弧の中に値や式が無い、空の状態の場合はエラーとなること
		cell.setFormula("()+3");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("()-3");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("()*3");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("()/3");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("()/3");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
	}

	public void testBadFormula3() {
		// 式の末尾に不正な文字が付いている場合はエラーとなること
		cell.setFormula("1+1!");
		assertTrue(cell.getValue() instanceof Value.Error);
		cell.setFormula("1+1$");
		assertTrue(cell.getValue() instanceof Value.Error);
		cell.setFormula("1+1@");
		assertTrue(cell.getValue() instanceof Value.Error);
		cell.setFormula("1+1..");
		assertTrue(cell.getValue() instanceof Value.Error);
		cell.setFormula("1+1\\");
		assertTrue(cell.getValue() instanceof Value.Error);
		cell.setFormula("1+1,");
		assertTrue(cell.getValue() instanceof Value.Error);
		cell.setFormula("1+1'");
		assertTrue(cell.getValue() instanceof Value.Error);

	}

	public void testBadFormula4() {
		// 式の中の数値のフォーマットが不正の場合エラーとなること(例外のスローではない)
		cell.setFormula("1..1");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());

	}

	public void testCalculation() throws Exception {

//		sheet.setMathContext(new MathContext(3, RoundingMode.HALF_UP));
		sheet.getCell("targetCell").setFormula("1");

		cell.setFormula("1+1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(1+1));
		cell.setFormula("1-1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(1-1));
		cell.setFormula("1*1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(1*1));
		cell.setFormula("1/1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(1/1));

		cell.setFormula("(2+3)*2");
		assertEquals(cell.getValue().asNumber(), new BigDecimal((2+3)*2));
		cell.setFormula("(1+(2+3))*2");
		assertEquals(cell.getValue().asNumber(), new BigDecimal((1.0+(2.0+3.0))*2.0));
		cell.setFormula("3-2-1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(3-2-1));
		cell.setFormula("4-5-3-4-5-1-6-4-5-1-2-3-4");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(4-5-3-4-5-1-6-4-5-1-2-3-4));
		cell.setFormula("+2+4");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(+2+4));
		cell.setFormula("+2+4-4+5+3-4-2-9+4+4+4");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(+2+4-4+5+3-4-2-9+4+4+4));
		cell.setFormula("-1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(-1));
		cell.setFormula("-(1+1)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(-(1+1)));
		cell.setFormula("-4--1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(-4-(-1)));
		cell.setFormula("-4--1-2");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(-4-(-1)-2));
		cell.setFormula("-4--1-2-3-4-2--4--5");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(-4-(-1)-2-3-4-2-(-4)-(-5)));
		cell.setFormula("-4--1-2-3-4-2--4------4++++---++--4");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(-4-(-1)-2-3-4-2-(-4)-(-(-(-(-(-4)))))+(+(+(+(-(-(-(+(+(-(-4))))))))))));
		cell.setFormula("-(-4)-(-(-(-(-(-4)))))+(+(+(+(-(-(-(+(+(-(-4))))))))))");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(-(-4)-(-(-(-(-(-4)))))+(+(+(+(-(-(-(+(+(-(-4))))))))))));

		cell.setFormula("4+--4--1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(4+-(-4)-(-1)));
		cell.setFormula("+2+4-4+5+3-4-2-9+4+4++4+--4--1-2-3-4-2--4------4++++---++--4");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(+2+4-4+5+3-4-2-9+4+4+(+4)+-(-4)-(-1)-2-3-4-2-(-4)-(-(-(-(-(-4)))))+(+(+(+(-(-(-(+(+(-(-4))))))))))));
		cell.setFormula("+2+4-4+5+3-4-2-9+4+4+(+4)+-(-4)-(-1)-2-3-4-2-(-4)-(-(-(-(-(-4)))))+(+(+(+(-(-(-(+(+(-(-4))))))))))");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(+2+4-4+5+3-4-2-9+4+4+(+4)+-(-4)-(-1)-2-3-4-2-(-4)-(-(-(-(-(-4)))))+(+(+(+(-(-(-(+(+(-(-4))))))))))));
		cell.setFormula("(1+2*3)*(4/2+3)-(9-8-6-(-1))");
		assertEquals(cell.getValue().asNumber(), new BigDecimal((1+2*3)*(4/2+3)-(9-8-6-(-1))));

		cell.setFormula("-1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-1"));
		cell.setFormula("--1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("1"));
		cell.setFormula("---1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-1"));
		cell.setFormula("+1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("1"));
		cell.setFormula("-+1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-1"));
		cell.setFormula("--++-+-+1");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("1"));


	}

	public void testCalculation2() {
		cell.setFormula("1.1+2.2");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("1.1").add(new BigDecimal("2.2")));
		cell.setFormula("-1.1+2.2");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-1.1").add(new BigDecimal("2.2")));
		cell.setFormula("-1.1+-2.2");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-1.1").add(new BigDecimal("-2.2")));
		cell.setFormula("-1.1+(-2.2)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-1.1").add(new BigDecimal("-2.2")));
		cell.setFormula("-(1.1)+(-2.2)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("-1").multiply(new BigDecimal("1.1")).add(new BigDecimal("-2.2")));

		MathContext mc = sheet.getMathContext();

		cell.setFormula("1.1/6.6");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("1.1").divide(new BigDecimal("6.6"), mc));

		cell.setFormula("1.1+(2.2+3.3)*(4.4-5.5)/6.6");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("2.2").add(new BigDecimal("3.3")).multiply(new BigDecimal("4.4").subtract(new BigDecimal("5.5"))).divide(new BigDecimal("6.6"), mc).add(new BigDecimal("1.1")));

	}

	public void testCalculation3() {
		cell.setFormula("1/0");
		assertEquals(cell.getValue(), new Value.Error(ErrorKind.DIVIDE_BY_ZERO));

	}

	public void testCalculation4() {
		cell.setBooleanValue(true);
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setBooleanValue(false);
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());

		cell.setFormula("true=true");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("true=true=true");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("true=false");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("true=false=true");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());

		cell.setFormula("1=1");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("SUM(1,2,3)=6");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		// 比較は左から順に計算する(DESIGN.md 3.4)。(1=1)=1 は TRUE=1 で、論理値と数値は等しくない
		cell.setFormula("1=1=1");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("1=2=3");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("SUM(1,2,3)=6=(10-4)");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("1=1=true");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("1+1/2=1.5");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("-1+(-1)/2=-1.5");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("(1=1)=true");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());

		Cell cell1 = sheet.addCell("cell1").setNumberValue("1");
		Cell cell2 = sheet.addCell("cell2").setNumberValue("1");
		Cell compareCell = sheet.addCell("compare").setFormula("cell1=cell2");
		assertTrue(compareCell.getValue() instanceof Value.Bool);
		assertTrue(compareCell.getValue().asBoolean());
		cell1.setNumberValue("2");
		assertTrue(compareCell.getValue() instanceof Value.Bool);
		assertFalse(compareCell.getValue().asBoolean());
		cell1.setNumberValue("-1");
		assertTrue(compareCell.getValue() instanceof Value.Bool);
		assertFalse(compareCell.getValue().asBoolean());
		cell1.setBooleanValue(true);
		assertTrue(compareCell.getValue() instanceof Value.Bool);
		assertFalse(compareCell.getValue().asBoolean());
		cell1.setBooleanValue(false);
		assertTrue(compareCell.getValue() instanceof Value.Bool);
		assertFalse(compareCell.getValue().asBoolean());
		cell1.setStringValue("abcde");
		assertTrue(compareCell.getValue() instanceof Value.Bool);
		assertFalse(compareCell.getValue().asBoolean());
		cell1.setNumberValue("1");
		cell2.setNumberValue("2");
		compareCell.setFormula("SUM(cell1, cell2) = 3");
		assertTrue(compareCell.getValue() instanceof Value.Bool);
		assertTrue(compareCell.getValue().asBoolean());
	}

	public void testCalculation5() {
		cell.setFormula("1<>2");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("1<2");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("1<=2");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("1>2");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("1>=2");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());

		cell.setFormula("-2<>-1");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("-2<-1");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("-2<=-1");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("-2>-1");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("-2>=-1");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());

		cell.setFormula("1+1<>2+2");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("1/1.234<2/2.345");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("1*2<=2*2");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("SUM(1,2,3)>SUM(2,3,4)");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("(1+2-3)>=(3+4+5)");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());

		cell.setFormula("true <> true");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("true < false");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		// 論理値どうしも大小を比べられる(Excel と同じく FALSE < TRUE)
		cell.setFormula("true <= true");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("true > true");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertFalse(cell.getValue().asBoolean());
		cell.setFormula("true >= true");
		assertTrue(cell.getValue() instanceof Value.Bool);
		assertTrue(cell.getValue().asBoolean());

	}

	public void testCalculation6() {
		cell.setFormula("true+true");
		assertTrue(cell.getValue() instanceof Value.Numeric);
		assertEquals(new BigDecimal("2"), cell.getValue().asNumber());
		cell.setFormula("true+false");
		assertTrue(cell.getValue() instanceof Value.Numeric);
		assertEquals(new BigDecimal("1"), cell.getValue().asNumber());
		cell.setFormula("true-true");
		assertTrue(cell.getValue() instanceof Value.Numeric);
		assertEquals(new BigDecimal("0"), cell.getValue().asNumber());
		cell.setFormula("SUM(true,true,true,false,true)");
		assertTrue(cell.getValue() instanceof Value.Numeric);
		assertEquals(new BigDecimal("4"), cell.getValue().asNumber());
	}

	public void testCalculation7() {
		cell.setFormula("\"abcd\"&\"efg\"");
		assertEquals("abcdefg", cell.getValue().asText());
		cell.setFormula("\"abcd\"  &  \"efg\"");
		assertEquals("abcdefg", cell.getValue().asText());

		cell.setFormula("&\"efg\"");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("\"efg\"&");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setFormula("\"abcd\"  && \"efg\"");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());

		cell.setFormula("\"abcd&\"&\"efg\"");
		assertEquals("abcd&efg", cell.getValue().asText());
		cell.setFormula("\"&abcd&\"&\"&efg&\"");
		assertEquals("&abcd&&efg&", cell.getValue().asText());

		cell.setFormula("123&456");
		assertEquals("123456", cell.getValue().asText());
		cell.setFormula("123.321&456.654");
		assertEquals("123.321456.654", cell.getValue().asText());
		cell.setFormula("-123&-456");
		assertEquals("-123-456", cell.getValue().asText());

		cell.setFormula("\"abc\" & 123");
		assertEquals("abc123", cell.getValue().asText());
		cell.setFormula("\"abc\" & -123.456");
		assertEquals("abc-123.456", cell.getValue().asText());
		cell.setFormula("\"abc\" & 123.456+100");
		assertEquals("abc223.456", cell.getValue().asText());
		cell.setFormula("33/3&\"abc\" & 123.456+100");
		assertEquals("11abc223.456", cell.getValue().asText());
		// 数値を文字列にするときは末尾の0を付けない(DESIGN.md 1.2)
		cell.setFormula("\"abc\" & 123.456+100-(0.456+3)");
		assertEquals("abc220", cell.getValue().asText());
	}

	public void testCalculation8() {
		// 空の式は解析できない式として扱う(Excel も = だけの式は入力させない)
		cell.setFormula("");
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		cell.setValue("=");
		assertEquals(ErrorKind.INVALID_FORMULA, cell.getValue().asErrorKind());
		// TODO: nullセット時の動作はnullpointerでいい？他も同様。
	}

	public void testCalculation9() {
		cell.setFormula("2^2");
		assertTrue(cell.getValue() instanceof Value.Numeric);
		assertEquals("4", cell.getValueString());
		cell.setFormula("4^(1/2)");
		assertTrue(cell.getValue() instanceof Value.Numeric);
		assertEquals("2", cell.getValueString());
	}

	/**
	 * 日付の計算は、日付の型(DESIGN.md 4.1)を決めるまで #VALUE! になること
	 */
	public void testDateCalculation() {
		sheet.addCell("dateCell1").setValue("2014/05/25 12:00:00");
		sheet.addCell("dateCell2").setValue("1:23:45");

		cell.setFormula("dateCell1 + dateCell2");
		assertEquals(ErrorKind.WRONG_VALUE, cell.getValue().asErrorKind());
		cell.setFormula("dateCell1 + 1");
		assertEquals(ErrorKind.WRONG_VALUE, cell.getValue().asErrorKind());
	}

	/**
	 * RPN で計算していたときの日付の計算(ミリ秒で足し引きして日付にする)。<br>
	 * TODO: 日付の型(DESIGN.md 4.1)を決めたら、決めた計算の決まりに合わせて書き直し、名前を test で始めて動かす
	 */
	/**
	 * 日時の計算は加減算だけ。数値は日数で、小数の部分は時刻(DESIGN.md 3.12)
	 */
	public void testDateCalculation() {
		sheet.addCell("d1").setValue("2014-05-25T12:00:00");
		sheet.addCell("d2").setValue("2014-05-26 18:00");
		sheet.addCell("day").setValue("2026-05-10");
		sheet.addCell("emptyCell");

		// 日時 ± 数値 は日時
		assertDateTime("2014-05-26T12:00:00.000", "d1 + 1");
		assertDateTime("2014-05-26T12:00:00.000", "1 + d1");
		assertDateTime("2014-05-24T12:00:00.000", "d1 - 1");
		assertDateTime("2014-05-25T13:00:00.000", "d1 + 1/24");
		assertDateTime("2014-05-25T13:30:00.000", "d1 + 1.5/24");
		assertDateTime("2014-05-25T12:00:01.000", "d1 + 1/86400");
		assertDateTime("2014-05-25T12:00:00.001", "d1 + 1/86400000");
		// ミリ秒より細かい部分は丸める
		assertDateTime("2014-05-25T12:00:00.001", "d1 + 0.6/86400000");
		assertDateTime("2014-05-25T12:00:00.000", "d1 + 0.4/86400000");
		assertDateTime("2026-05-10T02:24:00.000", "day + 0.1");
		assertDateTime("2026-05-09T21:36:00.000", "day - 0.1");
		// 数値に変換できる値も足せる
		assertDateTime("2014-05-26T12:00:00.000", "d1 + \"1\"");
		assertDateTime("2014-05-26T12:00:00.000", "d1 + TRUE");
		assertDateTime("2014-05-25T12:00:00.000", "d1 + emptyCell");
		assertDateTime("2014-05-25T12:00:00.000", "+d1");
		assertError(ErrorKind.WRONG_VALUE, "d1 + \"a\"");

		// 日時 - 日時 は日数
		cell.setFormula("d2 - d1");
		assertEquals(0, new BigDecimal("1.25").compareTo(cell.getValue().asNumber()));
		cell.setFormula("d1 - d2");
		assertEquals(0, new BigDecimal("-1.25").compareTo(cell.getValue().asNumber()));
		cell.setFormula("d1 - d1");
		assertEquals(0, BigDecimal.ZERO.compareTo(cell.getValue().asNumber()));
		cell.setFormula("(d2 - d1) * 24");
		assertEquals(0, new BigDecimal("30").compareTo(cell.getValue().asNumber()));

		// ほかの算術演算は #VALUE!
		assertError(ErrorKind.WRONG_VALUE, "d1 + d2");
		assertError(ErrorKind.WRONG_VALUE, "1 - d1");
		assertError(ErrorKind.WRONG_VALUE, "d1 * 2");
		assertError(ErrorKind.WRONG_VALUE, "d1 / 2");
		assertError(ErrorKind.WRONG_VALUE, "d1 ^ 2");
		assertError(ErrorKind.WRONG_VALUE, "-d1");
		assertError(ErrorKind.WRONG_VALUE, "d1%");
		// 式の中の文字列は日時として読まない
		assertError(ErrorKind.WRONG_VALUE, "\"2014-05-25\" + 1");

		// 扱える範囲の外は #NUM!
		sheet.addCell("last").setValue("9999-12-31T23:59:59.999");
		sheet.addCell("first").setValue("0000-01-01");
		assertError(ErrorKind.INVALID_NUMBER, "last + 1/86400000");
		assertError(ErrorKind.INVALID_NUMBER, "first - 1/86400000");
		assertError(ErrorKind.INVALID_NUMBER, "d1 + 10^20");
		cell.setFormula("last - first");
		assertTrue(cell.getValue() instanceof Value.Numeric);

		// & は決まった形の文字列
		cell.setFormula("d1 & \"\"");
		assertEquals("2014-05-25T12:00:00.000", cell.getValue().asText());
		cell.setFormula("\"day:\" & day");
		assertEquals("day:2026-05-10T00:00:00.000", cell.getValue().asText());

		// 参照先が変われば計算し直す
		cell.setFormula("d1 + 1");
		sheet.getCell("d1").setValue("2020-02-28");
		assertEquals("2020-02-29T00:00:00.000", cell.getValueString());
	}

	/**
	 * 日時どうしは時間の順。日時は 数値 < 文字列 < 論理値 の数値の位置。日時と数値の比較は #VALUE!(DESIGN.md 3.12)
	 */
	public void testDateComparison() {
		sheet.addCell("d1").setValue("2014-05-25T12:00:00");
		sheet.addCell("d2").setValue("2014-05-26");
		sheet.addCell("d3").setValue("2014-05-25 12:00:00.000");
		sheet.addCell("emptyCell");

		assertBool(true, "d1 < d2");
		assertBool(false, "d1 > d2");
		assertBool(true, "d1 = d3");
		assertBool(false, "d1 <> d3");
		assertBool(true, "d1 <= d3");
		assertBool(true, "d1 + 1 > d2");
		assertBool(true, "d1 < \"a\"");
		assertBool(true, "d1 < \"\"");
		assertBool(false, "d1 = \"\"");
		assertBool(true, "d1 < TRUE");
		assertBool(true, "\"a\" > d1");
		assertBool(false, "d1 = emptyCell");
		assertBool(true, "emptyCell < d1");
		assertBool(true, "d1 > emptyCell");

		assertError(ErrorKind.WRONG_VALUE, "d1 < 1");
		assertError(ErrorKind.WRONG_VALUE, "1 = d1");
		assertError(ErrorKind.WRONG_VALUE, "d1 <> 0");
	}

	/**
	 * 日時は数値にも論理値にも変換しない(DESIGN.md 3.12)
	 */
	public void testDateInFunctions() {
		sheet.addCell("d1").setValue("2014-05-25T12:00:00");
		assertError(ErrorKind.WRONG_VALUE, "IF(d1, 1, 2)");
		assertError(ErrorKind.WRONG_VALUE, "NOT(d1)");
		assertError(ErrorKind.WRONG_VALUE, "ABS(d1)");
		// 範囲(セルの参照も含む)の中では、文字列と同じく無視する
		cell.setFormula("SUM(d1, 1)");
		assertEquals(0, BigDecimal.ONE.compareTo(cell.getValue().asNumber()));
		assertError(ErrorKind.DIVIDE_BY_ZERO, "AVERAGE(d1)");
		// 日時を返す関数はそのまま通す
		cell.setFormula("IF(TRUE, d1, 0)");
		assertEquals("2014-05-25T12:00:00.000", cell.getValueString());
	}

	private void assertDateTime(String expected, String formula) {
		cell.setFormula(formula);
		assertTrue(formula + " -> " + cell.getValue(), cell.getValue() instanceof Value.DateTime);
		assertEquals(formula, expected, cell.getValueString());
	}

	private void assertError(ErrorKind expected, String formula) {
		cell.setFormula(formula);
		assertEquals(formula, new Value.Error(expected), cell.getValue());
	}

	private void assertBool(boolean expected, String formula) {
		cell.setFormula(formula);
		assertEquals(formula, new Value.Bool(expected), cell.getValue());
	}

	public void testFunctionCalculation() throws Exception {

//		sheet.setMathContext(new MathContext(3, RoundingMode.HALF_UP));
		sheet.getCell("targetCell").setFormula("1");

		// 引数の個数が合わなければ #VALUE!(DESIGN.md 2.6。Excel では SUM() は入力できない)
		cell.setFormula("SUM()");
		assertEquals(ErrorKind.WRONG_VALUE, cell.getValue().asErrorKind());
		cell.setFormula("SUM(1)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(1));
		cell.setFormula("SUM(1,2,3)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(6));
		cell.setFormula("SUM(1+1,2+2,3+3)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(12));
		cell.setFormula("SUM(1+1.1,2+2.2,3+3.3)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal("1").add(new BigDecimal("1.1")).add(new BigDecimal("2")).add(new BigDecimal("2.2")).add(new BigDecimal("3")).add(new BigDecimal("3.3")));

		cell.setFormula("SUM(1+-1,-2+2,3+-3)");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(0));
		cell.setFormula("SUM(1+(2+3),(1+(2+3)),(1+(2+(3+4))))");
		assertEquals(cell.getValue().asNumber(), new BigDecimal(22));

	}

	public void testFunctionCalculation2() {

		// エラー
		cell.setFormula("SUM(1,2,3)SUM(8)");
		assertEquals(CellStatus.ERROR, cell.getStatus());
		cell.setFormula("SUM(1,2,3)(SUM(8))");
		assertEquals(CellStatus.ERROR, cell.getStatus());

		// 左端に関数
		cell.setFormula("SUM(8)");
		assertEquals(new BigDecimal("8"), cell.getValue().asNumber());

		// 関数前の単項演算子
		cell.setFormula("+SUM(8)");
		assertEquals(new BigDecimal("+8"), cell.getValue().asNumber());
		cell.setFormula("-SUM(8)");
		assertEquals(new BigDecimal("-8"), cell.getValue().asNumber());

		// 関数前の四則演算子
		cell.setFormula("1+SUM(8)");
		assertEquals(new BigDecimal("9"), cell.getValue().asNumber());
		cell.setFormula("1-SUM(8)");
		assertEquals(new BigDecimal("-7"), cell.getValue().asNumber());
		cell.setFormula("1*SUM(8)");
		assertEquals(new BigDecimal("8"), cell.getValue().asNumber());
		cell.setFormula("1/-SUM(8)");
		assertEquals(new BigDecimal("-0.125"), cell.getValue().asNumber());

		// 関数前の論理演算子
		cell.setFormula("8=SUM(8)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("7<SUM(8)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("8<=SUM(8)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("9>SUM(8)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("8>=SUM(8)");
		assertTrue(cell.getValue().asBoolean());
		cell.setFormula("2<>SUM(8)");
		assertTrue(cell.getValue().asBoolean());

		// 関数前の文字列演算子
		cell.setFormula("\"abc\"&SUM(8)");
		assertEquals("abc8", cell.getValue().asText());

		// 関数前のカンマ
		cell.setFormula("SUM(8,SUM(10,SUM(20)))");
		assertEquals(new BigDecimal("38"), cell.getValue().asNumber());
	}

	public void testRecalcOrder() throws Exception {

		sheet.getCell("targetCell").setFormula("2");

		book.recalcDisable();
		cell.setFormula("1+1");
		book.recalcEnable();
		assertEquals(cell.getValue().asNumber(), new BigDecimal(1+1));

	}

	/**
	 * セル参照を行っている計算式セルの、参照先セルの値が変わった場合に計算式セルが再計算されること
	 * @throws Exception
	 */
	public void testRefer() throws Exception {

		sheet.getCell("targetCell").setFormula("3");

		Cell cell1 = sheet.addCell("Cell1").setNumberValue("1");
		Cell cell2 = sheet.addCell("Cell2").setNumberValue("2");
		Cell calcCell = sheet.addCell("calcCell").setFormula("Cell1+Cell2");
		assertEquals("3", calcCell.getValueString());
		cell2.setNumberValue("3");
		assertEquals("4", calcCell.getValueString());

		Cell calcCell2 = sheet.addCell("calcCell2").setFormula("calcCell + 3");
		assertEquals("7", calcCell2.getValueString());
		cell1.setNumberValue("2");
		assertEquals("8", calcCell2.getValueString());

		Cell calcCell3 = sheet.addCell("calcCell3").setFormula("calcCell2 + 4");
		assertEquals("12", calcCell3.getValueString());
		cell1.setNumberValue("3");
		assertEquals("13", calcCell3.getValueString());

		cell1.setNumberValue("4");
		assertEquals("14", calcCell3.getValueString());

		calcCell.setFormula("Cell1+Cell2+1");
		assertEquals("8", calcCell.getValueString());
		assertEquals("11", calcCell2.getValueString());
		assertEquals("15", calcCell3.getValueString());

		calcCell2.setFormula("calcCell + 4");
		assertEquals("12", calcCell2.getValueString());
		assertEquals("16", calcCell3.getValueString());
	}

	/**
	 * セル参照を行っている計算式セルの、参照先セルの値が変わった場合に計算式セルが再計算されること
	 * それを自動再計算を無効にした状態から再計算有効化した際にも正しく行えること
	 * @throws Exception
	 */
	public void testReferWithCalcDisable() throws Exception {

		sheet.getCell("targetCell").setFormula("4");

		book.recalcDisable();
		Cell cell1 = sheet.addCell("Cell1").setNumberValue("1");
		Cell cell2 = sheet.addCell("Cell2").setNumberValue("2");
		Cell calcCell = sheet.addCell("calcCell").setFormula("Cell1+Cell2");
//		assertEquals("3", calcCell.getString());
		cell2.setNumberValue("3");
//		assertEquals("4", calcCell.getString());

		Cell calcCell2 = sheet.addCell("calcCell2").setFormula("calcCell + 3");
//		assertEquals("7", calcCell2.getString());
		cell1.setNumberValue("2");
//		assertEquals("8", calcCell2.getString());

		Cell calcCell3 = sheet.addCell("calcCell3").setFormula("calcCell2 + 4");
//		assertEquals("12", calcCell3.getString());
		cell1.setNumberValue("3");
//		assertEquals("13", calcCell3.getString());

		cell1.setNumberValue("4");
//		assertEquals("14", calcCell3.getString());

		calcCell.setFormula("Cell1+Cell2+1");
//		assertEquals("8", calcCell.getString());
//		assertEquals("11", calcCell2.getString());
//		assertEquals("15", calcCell3.getString());

		calcCell2.setFormula("calcCell + 4");
		book.recalcEnable();
		assertEquals("8", calcCell.getValueString());
		assertEquals("12", calcCell2.getValueString());
		assertEquals("16", calcCell3.getValueString());

	}

	/**
	 * 参照を利用した再計算が正しく行えること
	 * @throws Exception
	 */
	public void testReferCalc() throws Exception {

		sheet.getCell("targetCell").setFormula("5");

		sheet.addCell("cell1").setNumberValue("1");
		sheet.addCell("cell2").setNumberValue("2");

		sheet.addCell("altCell").setFormula("cell2");

		sheet.addCell("cell3").setFormula("cell1+cell2");
		sheet.addCell("cell4").setFormula("cell3");
		sheet.addCell("cell5").setFormula("cell4+altCell");

		assertEquals("2", sheet.getCell("altCell").getValueString());
		assertEquals("5", sheet.getCell("cell5").getValueString());

		book.recalcDisable();
		sheet.addCell("cell2").setNumberValue("3");
		sheet.addCell("altCell").setFormula("cell2");

		sheet.addCell("cell3").setFormula("cell1+cell2");
		sheet.addCell("cell4").setFormula("cell3");
		sheet.addCell("cell5").setFormula("cell4+altCell");
		book.recalcEnable();
		assertEquals("3", sheet.getCell("altCell").getValueString());
		assertEquals("7", sheet.getCell("cell5").getValueString());

		book.recalcDisable();
		sheet.addCell("cell2").setNumberValue("4");
//		sheet.addCell("cell5").setFormula("cell4+altCell");
//		sheet.addCell("altCell").setFormula("cell2");

//		sheet.addCell("cell3").setFormula("cell1+cell2");
//		sheet.addCell("cell4").setFormula("cell3");
		book.recalcEnable();
		assertEquals("4", sheet.getCell("altCell").getValueString());
		assertEquals("9", sheet.getCell("cell5").getValueString());


	}

	/**
	 * 参照先が存在しない状態の計算式の計算結果がセルのエラーとなること
	 * @throws Exception
	 */
	public void testRefErrorToNormalResult() throws Exception {
		sheet.addCell("cell1").setFormula("cell2");
		assertEquals("#INVALID_REFERENCE!", sheet.getCell("cell1").getValueString());
		sheet.addCell("cell2").setNumberValue("10");
		assertEquals("10", sheet.getCell("cell1").getValueString());
		sheet.addCell("cell2").setFormula("cell3");
		assertEquals("#INVALID_REFERENCE!", sheet.getCell("cell1").getValueString());
		assertEquals("#INVALID_REFERENCE!", sheet.getCell("cell2").getValueString());
		sheet.addCell("cell3").setNumberValue("10");
		assertEquals("10", sheet.getCell("cell1").getValueString());
		assertEquals("10", sheet.getCell("cell2").getValueString());
		assertEquals("10", sheet.getCell("cell3").getValueString());
	}

	/**
	 * 循環参照している場合に関係するセルすべてが循環参照エラーとなること
	 * また循環参照が解消された際にはエラーから回復すること
	 * @throws Exception
	 */
	public void testCirculerReferenceCalc() throws Exception {

		sheet.addCell("cell1").setFormula("cell2");
		sheet.addCell("cell2").setFormula("cell3");
		sheet.addCell("cell3").setFormula("cell1");
		assertEquals("#CIRCULAR_REFERENCE!", sheet.getCell("cell1").getValueString());
		assertEquals("#CIRCULAR_REFERENCE!", sheet.getCell("cell2").getValueString());
		assertEquals("#CIRCULAR_REFERENCE!", sheet.getCell("cell3").getValueString());
		sheet.addCell("cell3").setNumberValue("11");
		assertEquals("11", sheet.getCell("cell1").getValueString());
		assertEquals("11", sheet.getCell("cell2").getValueString());
		assertEquals("11", sheet.getCell("cell3").getValueString());
		sheet.addCell("cell3").setFormula("cell1");
		assertEquals("#CIRCULAR_REFERENCE!", sheet.getCell("cell1").getValueString());
		assertEquals("#CIRCULAR_REFERENCE!", sheet.getCell("cell2").getValueString());
		assertEquals("#CIRCULAR_REFERENCE!", sheet.getCell("cell3").getValueString());

		sheet.addCell("cell2_1").setFormula("cell2");
		assertEquals("#CIRCULAR_REFERENCE!", sheet.getCell("cell2_1").getValueString());
		sheet.addCell("cell3").setNumberValue("11");
		assertEquals("11", sheet.getCell("cell1").getValueString());
		assertEquals("11", sheet.getCell("cell2").getValueString());
		assertEquals("11", sheet.getCell("cell2_1").getValueString());
		assertEquals("11", sheet.getCell("cell3").getValueString());
	}

	/**
	 * 不正な式のセルがInvalidFormulaエラーとなること。
	 * またこのセルを参照しているセルもエラーとなること。
	 */
	public void testInvalidFormula() {
		// 最初からInvalidFormulaのセルを参照したセルも同じくInvalidFormula
		sheet.addCell("cell1").setFormula("1+2#3");
		assertEquals("#INVALID_FORMULA!", sheet.getCell("cell1").getValueString());
		sheet.addCell("cell2").setFormula("cell1");
		assertEquals("#INVALID_FORMULA!", sheet.getCell("cell2").getValueString());

		// 正常だったセルがInvalidFormulaになったら、参照しているセルもその時点でInvalidFormula
		sheet.addCell("cell3").setFormula("1*2*3");
		assertEquals("6", sheet.getCell("cell3").getValueString());
		sheet.addCell("cell4").setFormula("cell3");
		assertEquals("6", sheet.getCell("cell3").getValueString());
		sheet.getCell("cell3").setFormula("1#2");
		assertEquals("#INVALID_FORMULA!", sheet.getCell("cell3").getValueString());
		assertEquals("#INVALID_FORMULA!", sheet.getCell("cell4").getValueString());

	}

	/**
	 * 異なるシートのセルを参照できること
	 * @throws IllegalStateException
	 * @throws ReferenceNotFoundException
	 */
	public void testAnotherSheetCalc() throws IllegalStateException, ReferenceNotFoundException {
		Sheet sheet2 = book.addSheet("sheet2");

		sheet.addCell("sheet_cell1").setNumberValue("10");
		sheet2.addCell("sheet2_cell1").setNumberValue("20");
		sheet.addCell("calcCell").setFormula("mySheet!sheet_cell1 + sheet2!sheet2_cell1");
		assertEquals(new BigDecimal("30"), sheet.getCell("calcCell").getValue().asNumber());
	}

	/**
	 * 異なるシートのテーブルを参照できること(#9)
	 */
	public void testAnotherSheetTableCalc() {
		Sheet sheet2 = book.addSheet("sheet2");
		Table table = sheet2.addTable("t#", 2, 2);
		table.getCell(1, 1).setNumberValue("1");
		table.getCell(2, 1).setNumberValue("2");
		table.getCell(1, 2).setNumberValue("3");
		table.getCell(2, 2).setNumberValue("4");

		sheet.addCell("address").setFormula("sheet2!t#R1C1 + 10");
		assertEquals(new BigDecimal("11"), sheet.getCell("address").getValue().asNumber());

		sheet.addCell("whole").setFormula("SUM(sheet2!t#)");
		assertEquals(new BigDecimal("10"), sheet.getCell("whole").getValue().asNumber());

		sheet.addCell("range").setFormula("SUM(sheet2!t#R1C1:R2C1)");
		assertEquals(new BigDecimal("3"), sheet.getCell("range").getValue().asNumber());

		// 参照先のテーブルの値を変えると再計算されること
		table.getCell(1, 1).setNumberValue("5");
		assertEquals(new BigDecimal("15"), sheet.getCell("address").getValue().asNumber());
		assertEquals(new BigDecimal("14"), sheet.getCell("whole").getValue().asNumber());
		assertEquals(new BigDecimal("7"), sheet.getCell("range").getValue().asNumber());
	}

	/**
	 * 異なるシートのグループを参照できること(#3)
	 */
	public void testAnotherSheetGroupCalc() {
		Sheet sheet2 = book.addSheet("sheet2");
		Cell c1 = sheet2.addCell("c1").setNumberValue("1");
		Cell c2 = sheet2.addCell("c2").setNumberValue("2");
		sheet2.addGroup("g@").addCell(c1).addCell(c2);

		sheet.addCell("groupSum").setFormula("SUM(sheet2!g@)");
		assertEquals(new BigDecimal("3"), sheet.getCell("groupSum").getValue().asNumber());

		// 参照先のグループのセルの値を変えると再計算されること
		c1.setNumberValue("5");
		assertEquals(new BigDecimal("7"), sheet.getCell("groupSum").getValue().asNumber());
	}

	/**
	 * true、falseで始まる名前のセルを参照できること(#10)
	 */
	public void testBooleanPrefixedCellName() {
		sheet.addCell("trueValue").setNumberValue("1");
		sheet.addCell("falsehood").setNumberValue("2");

		sheet.addCell("calc1").setFormula("trueValue + 1");
		assertEquals(new BigDecimal("2"), sheet.getCell("calc1").getValue().asNumber());

		sheet.addCell("calc2").setFormula("falsehood * 10");
		assertEquals(new BigDecimal("20"), sheet.getCell("calc2").getValue().asNumber());
	}

	/**
	 * 真偽値のリテラルは大文字と小文字を区別しないこと
	 */
	public void testBooleanLiteralIgnoreCase() {
		String[] trueLiterals = {"true", "TRUE", "True"};
		for (String literal : trueLiterals) {
			Cell c = sheet.addCell("t_" + literal);
			c.setFormula(literal);
			assertTrue(literal, c.getValue() instanceof Value.Bool);
			assertTrue(literal, c.getValue().asBoolean());
		}
		String[] falseLiterals = {"false", "FALSE", "False"};
		for (String literal : falseLiterals) {
			Cell c = sheet.addCell("f_" + literal);
			c.setFormula(literal);
			assertTrue(literal, c.getValue() instanceof Value.Bool);
			assertFalse(literal, c.getValue().asBoolean());
		}
	}

	/**
	 * デフォルトシート以外のシートの式に含まれる参照が完全修飾名でない場合、
	 * (デフォルトシートでなく)そのシートのセルを参照すること。
	 */
	public void testNonDefaultSheetCalc() {
		Sheet anotherSheet = book.addSheet("anotherSheet");
		book.getResolver().setCurrentSheet(sheet);

		anotherSheet.addCell("another1").setNumberValue("123");
		anotherSheet.addCell("another2").setFormula("another1 * 10");
		assertEquals("1230", anotherSheet.getCell("another2").getValueString());
	}

	/**
	 * MathContextの設定通りに丸め処理が行われること
	 * また、途中でMathContextを変更した場合、シート全体が再計算されること
	 */
	public void testMathContext() {

		sheet.setMathContext(new MathContext(5, RoundingMode.CEILING));
		sheet.addCell("cell1").setFormula("10/3");
		sheet.addCell("cell2").setFormula("cell1+10");

		Sheet s2 = book.addSheet("newSheet");
		s2.setMathContext(new MathContext(10, RoundingMode.CEILING));
		s2.addCell("newcell1").setFormula("mySheet!cell1");
		s2.addCell("newcell2").setFormula("newcell1");
		s2.addCell("newcell3").setFormula("10/3");

		assertEquals("3.3334", sheet.getCell("cell1").getValue().asNumber().toString());
		assertEquals("13.334", sheet.getCell("cell2").getValue().asNumber().toString());
		assertEquals("3.3334", s2.getCell("newcell1").getValue().asNumber().toString());
		assertEquals("3.3334", s2.getCell("newcell2").getValue().asNumber().toString());
		assertEquals("3.333333334", s2.getCell("newcell3").getValue().asNumber().toString());

		sheet.setMathContext(new MathContext(7, RoundingMode.FLOOR));
		assertEquals("3.333333", sheet.getCell("cell1").getValue().asNumber().toString());
		assertEquals("13.33333", sheet.getCell("cell2").getValue().asNumber().toString());
		assertEquals("3.333333", s2.getCell("newcell1").getValue().asNumber().toString());
		assertEquals("3.333333", s2.getCell("newcell2").getValue().asNumber().toString());
		assertEquals("3.333333334", s2.getCell("newcell3").getValue().asNumber().toString());

	}
}
