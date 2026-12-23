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
package com.nissy_ki_chi.picosheet;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.nissy_ki_chi.picosheet.Cell.CellStatus;
import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.InvalidValuesException.Problem;

import junit.framework.TestCase;

/**
 * 値をまとめて入れる setValues(DESIGN.md 3.19)のテスト。
 */
public class SetValuesTest extends TestCase {

	private Book _book;
	private Sheet _sheet;
	/**
	 * 関数 COUNTED が呼ばれた回数
	 */
	private int _calls;

	@Override
	protected void setUp() {
		FunctionRegistry functions = FunctionRegistry.withBuiltins();
		functions.register("COUNTED", FunctionSpec.of(ParameterKind.VALUE), (args, context) -> {
			_calls++;
			return args.get(0) instanceof Argument.Single(Value value) ? value : null;
		});
		_book = new Book("b", functions);
		_book.addSheet("first");
		_sheet = _book.addSheet("main");
		_sheet.addCell("price").setNumberValue(100);
		_sheet.addCell("qty").setNumberValue(2);
		_sheet.addCell("other").setNumberValue(5);
		_sheet.addTable("rates#", 2, 1).getCell(2, 1).setNumberValue(1);
		_sheet.addCell("total").setFormula("COUNTED(price * qty * rates#R2C1)");
		_calls = 0;
	}

	private void assertNumber(String expected, String name) {
		assertEquals(0, new BigDecimal(expected).compareTo(_sheet.getCell(name).getValue().asNumber()));
	}

	private List<Problem> problemsOf(Map<String, ?> values) {
		try {
			_book.setValues(values);
		} catch (InvalidValuesException e) {
			return e.getProblems();
		}
		fail("InvalidValuesException expected");
		return null;
	}

	private void assertProblem(String name, Object value, String message) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(name, value);
		List<Problem> problems = problemsOf(values);
		assertEquals(1, problems.size());
		assertEquals(name, problems.get(0).name());
		assertTrue(problems.get(0).message(), problems.get(0).message().contains(message));
	}

	public void testCalculatesOnce() {
		assertSame(_book, _book.setValues(Map.of("main!price", 1200, "main!qty", 3, "main!rates#R2C1", 0.5)));
		assertNumber("1800", "total");
		assertEquals(1, _calls);
	}

	public void testCalculatesOnlyDependents() {
		_book.setValues(Map.of("main!other", 6));
		assertEquals(0, _calls);
	}

	public void testSheetUsesShortNames() {
		assertSame(_sheet, _sheet.setValues(Map.of("price", 10, "rates#R2C1", 3)));
		assertNumber("60", "total");
		try {
			_sheet.setValues(Map.of("main!price", 1));
			fail();
		} catch (InvalidValuesException e) {
			assertEquals("main!price", e.getProblems().get(0).name());
		}
	}

	private void assertSet(Object value, CellType type, Value expected) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("main!other", value);
		_book.setValues(values);
		assertEquals(type, _sheet.getCell("other").getCellType());
		assertEquals(expected, _sheet.getCell("other").getValue());
	}

	public void testTypes() {
		Value one = new Value.Numeric(BigDecimal.ONE);
		assertSet((byte) 1, CellType.NUMBER, one);
		assertSet((short) 1, CellType.NUMBER, one);
		assertSet(1, CellType.NUMBER, one);
		assertSet(1L, CellType.NUMBER, one);
		assertSet(BigInteger.ONE, CellType.NUMBER, one);
		assertSet(BigDecimal.ONE, CellType.NUMBER, one);
		assertSet(one, CellType.NUMBER, one);
		assertSet(0.1, CellType.NUMBER, new Value.Numeric(new BigDecimal("0.1")));
		assertSet(0.5f, CellType.NUMBER, new Value.Numeric(new BigDecimal("0.5")));
		// 文字列から型を推測しない
		assertSet("1200", CellType.STRING, new Value.Text("1200"));
		assertSet("=1+1", CellType.STRING, new Value.Text("=1+1"));
		assertSet("", CellType.STRING, new Value.Text(""));
		assertSet(true, CellType.BOOLEAN, new Value.Bool(true));
		LocalDateTime midnight = LocalDateTime.of(2026, 12, 24, 0, 0);
		assertSet(LocalDate.of(2026, 12, 24), CellType.DATE, new Value.DateTime(midnight));
		assertSet(midnight.plusNanos(1_000_001), CellType.DATE, new Value.DateTime(midnight.plusNanos(1_000_000)));
		assertSet(null, CellType.EMPTY, new Value.Empty());
		assertSet(1, CellType.NUMBER, one);
		assertSet(new Value.Empty(), CellType.EMPTY, new Value.Empty());
	}

	public void testNumberIsRounded() {
		_sheet.setMathContext(new MathContext(3));
		_book.setValues(Map.of("main!other", 1.2345, "main!price", new Value.Numeric(new BigDecimal("9.8765"))));
		assertNumber("1.23", "other");
		assertNumber("9.88", "price");
	}

	public void testEmptyRecalculates() {
		_book.setValues(Map.of("main!price", new Value.Empty()));
		assertNumber("0", "total");
	}

	public void testProblems() {
		assertProblem("price", 1, "fully qualified");
		assertProblem(null, 1, "fully qualified");
		assertProblem("none!price", 1, "No such sheet 'none'");
		assertProblem("main!none", 1, "No such cell");
		assertProblem("main!main!price", 1, "must not have a sheet name");
		assertProblem("main!rates#", 1, "No such cell");
		assertProblem("main!rates#R3C1", 1, "No such cell");
		assertProblem("main!rates#R99999999999C1", 1, "No such cell");
		assertProblem("main!total", 1, "formula");
		assertProblem("main!price", new Date(), "java.util.Date");
		assertProblem("main!price", Double.NaN, "NaN");
		assertProblem("main!price", Float.POSITIVE_INFINITY, "Infinity");
		assertProblem("main!price", LocalDate.of(10000, 1, 1), "out of range");
		assertProblem("main!price", new Value.Error(Value.ErrorKind.NOT_AVAILABLE), "error value");
		_sheet.setMathContext(new MathContext(3, RoundingMode.UNNECESSARY));
		assertProblem("main!price", 1.2345, "Rounding");
	}

	public void testNothingChangesWhenThereIsAProblem() {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("main!price", 1200);
		values.put("main!nope", 1);
		values.put("main!rates#R2C1", 7);
		values.put("main!rates#R02C1", 8);
		values.put("main!total", 1);
		List<Problem> problems = problemsOf(values);
		assertEquals(List.of("main!nope", "main!rates#R02C1", "main!total"), problems.stream().map(Problem::name).toList());
		assertTrue(problems.get(1).message().contains("main!rates#R2C1"));
		assertNumber("100", "price");
		assertNumber("1", "rates#R2C1");
		assertNumber("200", "total");
		assertEquals(0, _calls);
	}

	public void testWhileRecalcIsDisabled() {
		_book.recalcDisable();
		_book.setValues(Map.of("main!price", 1200));
		assertFalse(_book.isRecalcEnable());
		assertNumber("1200", "price");
		assertNumber("200", "total");
		_book.recalcEnable();
		assertNumber("2400", "total");
		assertEquals(CellStatus.CALCULATED, _sheet.getCell("total").getStatus());
	}

	public void testEmptyMap() {
		_book.setValues(Map.of());
		assertEquals(0, _calls);
	}
}
