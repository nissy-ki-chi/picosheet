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
import java.util.List;
import java.util.Map;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.FunctionSpec;
import com.nissy_ki_chi.picosheet.InvalidValuesException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;
import com.nissy_ki_chi.picosheet.io.JsonWriter;
import com.nissy_ki_chi.picosheet.io.TextReadException;
import com.nissy_ki_chi.picosheet.io.TextReader;
import com.nissy_ki_chi.picosheet.io.XMLReadException;
import com.nissy_ki_chi.picosheet.io.XMLReader;
import com.nissy_ki_chi.picosheet.io.XMLWriter;

import junit.framework.TestCase;

/**
 * 値の大きさの上限(DESIGN.md 3.24)のテスト。<br>
 * 上限がないと、終わらないかメモリが足りなくなる式を使う。
 */
public class LimitsTest extends TestCase {

	private Book _book;
	private Sheet _sheet;

	@Override
	protected void setUp() {
		_book = new Book("b");
		_sheet = _book.addSheet("s");
	}

	private Value eval(String formula, MathContext mc) {
		_sheet.setMathContext(mc);
		return _sheet.addCell("work").setFormula(formula).getValue();
	}

	private void assertError(ErrorKind kind, String formula, MathContext mc) {
		assertEquals(formula, new Value.Error(kind), eval(formula, mc));
	}

	private void assertNumber(String expected, String formula, MathContext mc) {
		Value value = eval(formula, mc);
		assertTrue(formula + " : " + value.getClass(), value instanceof Value.Numeric);
		assertEquals(formula, 0, new BigDecimal(expected).compareTo(value.asNumber()));
	}

	/**
	 * 巨大な数値は #NUM! になり、文字列への変換や MOD でメモリや時間を使い切らないこと
	 */
	public void testHugeNumber() {
		for (MathContext mc : List.of(MathContext.DECIMAL64, MathContext.UNLIMITED)) {
			assertError(ErrorKind.INVALID_NUMBER, "10^999999999", mc);
			assertError(ErrorKind.INVALID_NUMBER, "10^999999999&\"\"", mc);
			assertError(ErrorKind.INVALID_NUMBER, "MOD(10^100000000,3)", mc);
			assertError(ErrorKind.INVALID_NUMBER, "3^999999999", mc);
			assertError(ErrorKind.INVALID_NUMBER, "\"1e999999999\"+1", mc);
			assertError(ErrorKind.INVALID_NUMBER, "SUM(\"1e999999999\",1)", mc);
			assertError(ErrorKind.INVALID_NUMBER, "10^9999*10", mc);
			assertNumber("1E+9999", "10^9999", mc);
			assertNumber("1", "MOD(10^9999,3)", mc);
			assertNumber("1", "1.0^999999999", mc);
			assertNumber("1", "(-1)^999999998", mc);
		}
	}

	/**
	 * 小さすぎる値は0になり、有効桁数が0なら #NUM! になること
	 */
	public void testTinyNumber() {
		assertNumber("1E-10000", "10^-10000", MathContext.DECIMAL64);
		assertNumber("0", "10^-10001", MathContext.DECIMAL64);
		assertNumber("0", "10^-10000/10", MathContext.DECIMAL64);
		assertEquals(new Value.Text("0"), eval("10^-999999999&\"\"", MathContext.DECIMAL64));
		assertNumber("1E-10000", "10^-10000", MathContext.UNLIMITED);
		assertError(ErrorKind.INVALID_NUMBER, "10^-10001", MathContext.UNLIMITED);
	}

	/**
	 * セルをつないで桁や文字を倍々に増やしても、上限で止まること
	 */
	public void testChain() {
		_sheet.setMathContext(MathContext.UNLIMITED);
		_sheet.addCell("n0").setNumberValue(new BigDecimal("3.7"));
		_sheet.addCell("t0").setTextValue("abc");
		for (int i = 1; i <= 40; i++) {
			_sheet.addCell("n" + i).setFormula("n" + (i - 1) + "*n" + (i - 1));
			_sheet.addCell("t" + i).setFormula("t" + (i - 1) + "&t" + (i - 1));
		}
		assertEquals(new Value.Error(ErrorKind.INVALID_NUMBER), _sheet.getCell("n40").getValue());
		assertEquals(new Value.Error(ErrorKind.WRONG_VALUE), _sheet.getCell("t40").getValue());
	}

	/**
	 * 文字列は32767文字まで作れること。セルに入れた長い文字列は、参照するだけなら使えること
	 */
	public void testText() {
		Cell text = _sheet.addCell("t").setTextValue("a".repeat(32_766));
		assertEquals(new Value.Text("a".repeat(32_767)), eval("t&\"a\"", MathContext.DECIMAL64));
		assertError(ErrorKind.WRONG_VALUE, "t&\"ab\"", MathContext.DECIMAL64);
		text.setTextValue("a".repeat(40_000));
		assertEquals(text.getValue(), eval("t", MathContext.DECIMAL64));
		assertError(ErrorKind.WRONG_VALUE, "t&\"\"", MathContext.DECIMAL64);
	}

	/**
	 * 利用者が登録した関数の結果にも上限があること
	 */
	public void testRegisteredFunction() {
		_book.getFunctions().register("BIG", FunctionSpec.of(),
				(args, context) -> new Value.Numeric(new BigDecimal("1E+999999999")));
		_book.getFunctions().register("LONG", FunctionSpec.of(),
				(args, context) -> new Value.Text("a".repeat(32_768)));
		assertError(ErrorKind.INVALID_NUMBER, "BIG()&\"\"", MathContext.DECIMAL64);
		assertError(ErrorKind.WRONG_VALUE, "LONG()", MathContext.DECIMAL64);
	}

	/**
	 * 大きすぎる数値はセルに入れられず、セルは元のままであること
	 */
	public void testInput() throws Exception {
		Cell cell = _sheet.addCell("a").setNumberValue(1);
		for (String number : List.of("1E+10000", "-1E+999999999", "1E-10001")) {
			try {
				cell.setNumberValue(new BigDecimal(number));
				fail(number);
			} catch (IllegalArgumentException e) {
				assertEquals(BigDecimal.ONE, cell.getValue().asNumber());
			}
			try {
				_book.setValues(Map.of("s!a", new BigDecimal(number)));
				fail(number);
			} catch (InvalidValuesException e) {
				assertEquals(BigDecimal.ONE, cell.getValue().asNumber());
			}
		}
		// 型を推測するときは文字列になる
		assertEquals(CellType.STRING, _sheet.addCell("b").setValue("1e999999999").getCellType());

		cell.setNumberValue(new BigDecimal("0E-999999999"));
		assertEquals(BigDecimal.ZERO, cell.getValue().asNumber());
		cell.setNumberValue(new BigDecimal("1E+9999"));
		assertTrue(new JsonWriter().write(_book).length() < 20_000);
	}

	/**
	 * 上限に近い小さい値も、XML で元に戻ること
	 */
	public void testXmlRoundTrip() throws Exception {
		_sheet.setMathContext(new MathContext(1000));
		BigDecimal number = BigDecimal.ONE.divide(new BigDecimal("3E+9999"), new MathContext(1000));
		_sheet.addCell("a").setNumberValue(number);
		Book book = new XMLReader().read(new XMLWriter().write(_book));
		assertEquals(number, book.getSheet("s").getCell("a").getValue().asNumber());
	}

	/**
	 * 有効桁数は1000までで、0(無制限)は使えること
	 */
	public void testPrecision() throws Exception {
		_sheet.setMathContext(new MathContext(1000));
		_sheet.setMathContext(MathContext.UNLIMITED);
		try {
			_sheet.setMathContext(new MathContext(1001));
			fail();
		} catch (IllegalArgumentException e) {
			assertEquals(0, _sheet.getMathContext().getPrecision());
		}
		try {
			new TextReader().read("book b\nsheet s [precision = 1001]");
			fail();
		} catch (TextReadException e) {
			assertTrue(e.getMessage(), e.getMessage().contains("1000 or less"));
		}
		try {
			new XMLReader().read("<book name=\"b\"><sheet name=\"s\" precision=\"1001\">"
					+ "<cell name=\"a\" type=\"num\">1E+999999999</cell></sheet></book>");
			fail();
		} catch (XMLReadException e) {
			assertEquals(2, e.getProblems().size());
		}
		try {
			new TextReader().read("book b\nsheet s\na = 1" + "0".repeat(10_000));
			fail();
		} catch (TextReadException e) {
			assertEquals(1, e.getProblems().size());
			assertEquals(3, e.getProblems().get(0).line());
		}
	}
}
