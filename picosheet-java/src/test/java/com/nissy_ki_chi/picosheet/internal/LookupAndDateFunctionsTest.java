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
package com.nissy_ki_chi.picosheet.internal;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.nissy_ki_chi.picosheet.Argument;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import junit.framework.TestCase;

/**
 * 日時・判定・条件付き集計・検索の関数のテスト。<br>
 * 期待する値は、違うと書いたところを除いて、Excel(16.0)で確かめた結果と同じにしている。
 */
public class LookupAndDateFunctionsTest extends TestCase {

	private static final Value EMPTY = new Value.Empty();

	private static final Value.Error NOT_FOUND = new Value.Error(ErrorKind.INVALID_REFERENCE);

	private final Map<String, Value> _cells = new HashMap<>();
	private final Map<String, Argument> _tables = new HashMap<>();

	private final Evaluator.ReferenceLookup _lookup = new Evaluator.ReferenceLookup() {
		@Override
		public Value valueOf(Expr.Reference reference) {
			return _cells.getOrDefault(reference.reference(), NOT_FOUND);
		}

		@Override
		public Argument areaOf(Expr.TableReference table) {
			return _tables.getOrDefault(table.tableReference(), new Argument.Single(NOT_FOUND));
		}

		@Override
		public Argument bagOf(Expr.GroupReference group) {
			return _tables.getOrDefault(group.groupReference(), new Argument.Single(NOT_FOUND));
		}
	};

	private Value eval(String formula) {
		Formula parsed = FormulaParser.makeFormula(formula);
		assertTrue(formula + " : " + parsed, parsed instanceof Formula.Parsed);
		Evaluator evaluator = new Evaluator(MathContext.DECIMAL64, _lookup, FunctionTable.withBuiltins());
		return evaluator.evaluate(((Formula.Parsed) parsed).expr());
	}

	private void assertNumber(String expected, String formula) {
		Value value = eval(formula);
		assertTrue(formula + " : " + value, value instanceof Value.Numeric);
		BigDecimal actual = ((Value.Numeric) value).value();
		assertTrue(formula + " : expected " + expected + " but " + actual,
				new BigDecimal(expected).compareTo(actual) == 0);
	}

	private void assertText(String expected, String formula) {
		assertEquals(formula, new Value.Text(expected), eval(formula));
	}

	private void assertBool(boolean expected, String formula) {
		assertEquals(formula, new Value.Bool(expected), eval(formula));
	}

	private void assertError(ErrorKind expected, String formula) {
		Value value = eval(formula);
		assertTrue(formula + " : " + value, value instanceof Value.Error);
		assertEquals(formula, expected, value.asErrorKind());
	}

	private void assertDate(String expected, String formula) {
		assertEquals(formula, new Value.DateTime(LocalDateTime.parse(expected + "T00:00:00")), eval(formula));
	}

	private void column(String name, Value... values) {
		_tables.put(name, new ValueArea(values.length, 1, List.of(values)));
	}

	private static Value num(String n) {
		return new Value.Numeric(new BigDecimal(n));
	}

	private static Value text(String s) {
		return new Value.Text(s);
	}

	private static Value date(int year, int month, int day) {
		return new Value.DateTime(LocalDateTime.of(year, month, day, 0, 0));
	}

	private static Value error(ErrorKind kind) {
		return new Value.Error(kind);
	}

	// ---- 日時

	public void testDate() {
		assertDate("2026-05-10", "DATE(2026,5,10)");
		assertDate("2027-02-01", "DATE(2026,14,1)");
		assertDate("2026-02-28", "DATE(2026,3,0)");
		assertDate("1926-01-01", "DATE(26,1,1)");
		assertDate("3799-01-01", "DATE(1899,1,1)");
		// 小数は小さいほうの整数にする
		assertDate("2026-01-01", "DATE(2026.9,1.9,1.9)");
		assertDate("2025-12-30", "DATE(2026,1,-0.5)");
		assertDate("2025-11-01", "DATE(2026,-0.5,1)");
		assertDate("2026-01-01", "DATE(\"2026\",TRUE,1)");
		assertError(ErrorKind.INVALID_NUMBER, "DATE(-1,1,1)");
		assertError(ErrorKind.INVALID_NUMBER, "DATE(-0.5,1,1)");
		assertError(ErrorKind.INVALID_NUMBER, "DATE(10000,1,1)");
		assertError(ErrorKind.INVALID_NUMBER, "DATE(9999,13,1)");
		assertError(ErrorKind.INVALID_NUMBER, "DATE(2026,1,10^30)");
		assertError(ErrorKind.WRONG_VALUE, "DATE(2026,\"a\",1)");
		assertError(ErrorKind.WRONG_VALUE, "DATE(2026,1)");
		// Excel と違う: Excel は1900年より前なので #NUM!
		assertDate("1899-12-01", "DATE(1900,0,1)");
		// 日時のリテラルとは括弧で区別できる
		assertBool(true, "DATE(2026,5,10)=DATE \"2026-05-10\"");
	}

	public void testYearMonthDay() {
		assertNumber("2026", "YEAR(DATETIME \"2026-05-10T23:59\")");
		assertNumber("5", "MONTH(DATE \"2026-05-10\")");
		assertNumber("10", "DAY(DATE \"2026-05-10\")");
		// Excel と違う: 日時でなければ、空も数値も文字列もエラー
		_cells.put("empty", EMPTY);
		assertError(ErrorKind.WRONG_VALUE, "YEAR(empty)");
		assertError(ErrorKind.WRONG_VALUE, "YEAR(46152)");
		assertError(ErrorKind.WRONG_VALUE, "YEAR(\"2026-05-10\")");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "YEAR(1/0)");
	}

	public void testEdateAndEomonth() {
		assertDate("2026-02-28", "EDATE(DATE(2026,1,31),1)");
		assertDate("2026-02-28", "EDATE(DATE(2026,3,31)+0.5,-1)");
		assertDate("2026-02-28", "EDATE(DATE(2026,1,31),1.9)");
		assertDate("2025-12-31", "EDATE(DATE(2026,1,31),-1.9)");
		assertDate("2026-02-28", "EDATE(DATE(2026,1,31),\"1\")");
		assertError(ErrorKind.WRONG_VALUE, "EDATE(DATE(2026,1,31),TRUE)");
		assertError(ErrorKind.INVALID_NUMBER, "EDATE(DATE(9999,12,1),1)");
		assertError(ErrorKind.INVALID_NUMBER, "EDATE(DATE(2026,1,1),10^30)");
		assertError(ErrorKind.WRONG_VALUE, "EDATE(46053,1)");
		assertDate("2026-02-28", "EOMONTH(DATE(2026,1,15),1)");
		assertDate("2024-02-29", "EOMONTH(DATE(2024,1,15),1)");
		_cells.put("empty", EMPTY);
		assertDate("2026-01-31", "EOMONTH(DATE(2026,1,15),empty)");
		assertDate("9999-12-31", "EOMONTH(DATE(9999,12,1),0)");
	}

	// ---- 判定

	public void testIsFunctions() {
		_cells.put("empty", EMPTY);
		_cells.put("blank", text(""));
		_cells.put("err", error(ErrorKind.DIVIDE_BY_ZERO));
		_cells.put("d", date(2026, 5, 10));
		assertBool(true, "ISBLANK(empty)");
		assertBool(false, "ISBLANK(blank)");
		assertBool(false, "ISBLANK(err)");
		assertBool(false, "ISBLANK(\"\")");
		assertBool(true, "ISERROR(1/0)");
		assertBool(true, "ISERROR(nothing)");
		assertBool(false, "ISERROR(empty)");
		assertBool(true, "ISNUMBER(1)");
		assertBool(true, "ISNUMBER(d)");
		assertBool(false, "ISNUMBER(empty)");
		assertBool(false, "ISNUMBER(TRUE)");
		assertBool(false, "ISNUMBER(\"1\")");
		assertBool(false, "ISNUMBER(1/0)");
		// ISDATE は Excel にない
		assertBool(true, "ISDATE(d)");
		assertBool(true, "ISDATE(d+0.5)");
		assertBool(false, "ISDATE(46152)");
		assertBool(false, "ISDATE(\"2026-05-10\")");
		assertBool(false, "ISDATE(empty)");
		assertBool(false, "ISDATE(1/0)");
		column("t#", num("1"), num("2"));
		assertError(ErrorKind.WRONG_VALUE, "ISNUMBER(t#)");
	}

	// ---- 条件付きの集計

	/**
	 * いろいろな型の13行。b# の値は 2 の (行 - 1) 乗なので、合計から、どの行が合ったかが分かる
	 */
	private void putMixed() {
		column("a#", num("10"), text("10"), new Value.Bool(true), error(ErrorKind.DIVIDE_BY_ZERO), EMPTY, text(""),
				text("Tokyo"), text("tokyo tower"), date(2026, 5, 10), num("20"), text("a*b"), num("0"),
				error(ErrorKind.NOT_AVAILABLE));
		putPowers(13);
	}

	private void putPowers(int size) {
		Value[] powers = new Value[size];
		for (int i = 0; i < size; i++) {
			powers[i] = new Value.Numeric(BigDecimal.valueOf(1L << i));
		}
		column("b#", powers);
	}

	public void testSumIfCriteria() {
		putMixed();
		_cells.put("empty", EMPTY);
		Map<String, String> expected = new HashMap<>();
		expected.put("10", "3");
		expected.put("\"10\"", "3");
		expected.put("\"=10\"", "3");
		expected.put("\"= 10\"", "3");
		expected.put("\"<>10\"", "8190");
		expected.put("\"=\"", "16");
		expected.put("\"\"", "48");
		expected.put("\"<>\"", "8175");
		expected.put("empty", "2048");
		expected.put("TRUE", "4");
		expected.put("\"TRUE\"", "4");
		expected.put("\"<>TRUE\"", "8187");
		expected.put("\">TRUE\"", "0");
		expected.put("\">=TRUE\"", "4");
		expected.put("\"tokyo\"", "64");
		expected.put("\"tokyo*\"", "192");
		expected.put("\"<>tokyo*\"", "7999");
		expected.put("\"*\"", "1250");
		expected.put("\"a~*b\"", "1024");
		expected.put("\"1*\"", "2");
		expected.put("\"??\"", "2");
		expected.put("\">a\"", "1216");
		expected.put("\">=tokyo*\"", "0");
		expected.put("\">\"", "0");
		expected.put("\"<\"", "0");
		expected.put("\"==\"", "0");
		expected.put("DATE(2026,5,10)", "256");
		expected.put("\">=\"&DATE(2026,1,1)", "256");
		// Excel と違う: 数値の大小の条件に日時は合わない(Excel では 769 と 2817)
		expected.put("\">=10\"", "513");
		expected.put("\">=0\"", "2561");
		expected.put("\"<=10\"", "2049");
		// Excel と違う: 文字列のエラー名はただの文字列(Excel では 4096)
		expected.put("\"#N/A\"", "0");
		expected.forEach((criteria, sum) -> assertNumber(sum, "SUMIF(a#," + criteria + ",b#)"));
	}

	public void testSumIfTextThatLooksLikeValues() {
		column("a#", text("TRUE"), new Value.Bool(true), text(" 10"), text("10.0"), num("10"), text("2026-05-10"),
				date(2026, 5, 10), text("1e1"), text("abc"));
		putPowers(9);
		assertNumber("2", "SUMIF(a#,TRUE,b#)");
		assertNumber("509", "SUMIF(a#,\"<>TRUE\",b#)");
		assertNumber("156", "SUMIF(a#,10,b#)");
		assertNumber("495", "SUMIF(a#,\"<>10\",b#)");
		assertNumber("96", "SUMIF(a#,\"2026-05-10\",b#)");
		assertNumber("96", "SUMIF(a#,DATE(2026,5,10),b#)");
		assertNumber("447", "SUMIF(a#,\"<>2026-05-10\",b#)");
		assertNumber("172", "SUMIF(a#,\"<abc\",b#)");
		assertNumber("428", "SUMIF(a#,\"<=abc\",b#)");
		assertNumber("0", "SUMIF(a#,\" abc\",b#)");
		assertNumber("0", "SUMIF(a#,\"a~bc\",b#)");
		assertNumber("0", "SUMIF(a#,\"abc~\",b#)");
		assertNumber("256", "SUMIF(a#,\"a??\",b#)");
	}

	public void testSumIfRangesAndErrors() {
		putMixed();
		// 合計する範囲を省くと、範囲そのものを足す。合ったエラーは結果になる
		assertNumber("30", "SUMIF(a#,\">0\")");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "SUMIF(a#,\"<>10\")");
		// 合計する範囲の数値でない値は無視する
		column("one#", num("1"), num("1"));
		column("s#", text("10"), new Value.Bool(true));
		assertNumber("0", "SUMIF(one#,\">0\",s#)");
		// Excel と違う: 大きさが違えばエラー
		assertError(ErrorKind.WRONG_VALUE, "SUMIF(one#,1,b#)");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "SUMIF(one#,1/0)");
		assertError(ErrorKind.WRONG_VALUE, "SUMIF(1,1)");
		assertError(ErrorKind.INVALID_REFERENCE, "SUMIF(nothing#,1)");
		// グループは、合計する範囲を省いたときだけ使える
		_tables.put("g@", new ValueBag(List.of(num("1"), num("5"), num("7"))));
		assertNumber("12", "SUMIF(g@,\">1\")");
		assertNumber("2", "COUNTIF(g@,\">1\")");
		assertError(ErrorKind.WRONG_VALUE, "SUMIF(g@,\">1\",one#)");
	}

	public void testCountIf() {
		putMixed();
		assertNumber("12", "COUNTIF(a#,\"<>10\")");
		assertNumber("2", "COUNTIF(a#,\"\")");
		assertNumber("1", "COUNTIF(a#,\"=\")");
		_tables.put("t#", new ValueArea(2, 2, List.of(num("1"), num("-1"), num("2"), text("3"))));
		assertNumber("2", "COUNTIF(t#,\">0\")");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "COUNTIF(t#,1/0)");
	}

	/**
	 * * が多くても時間がかかりすぎない
	 */
	public void testTextPattern() {
		assertTrue(new TextPattern("*a*b?").matches("xxaxxbbc"));
		assertFalse(new TextPattern("*a*b?").matches("xxaxxb"));
		assertTrue(new TextPattern("").matches(""));
		assertTrue(new TextPattern("**").matches(""));
		assertTrue(new TextPattern("~~~?").matches("~?"));
		assertTrue(new TextPattern("東?都*").matches("東京都庁"));
		assertFalse(new TextPattern("*a".repeat(30) + "b").matches("a".repeat(5000)));
	}

	// ---- 検索

	private void putRates() {
		_tables.put("t#", new ValueArea(5, 2, List.of(text("head"), text("h"), num("0"), text("a"), num("60"), text("b"),
				num("60"), text("c"), num("90"), text("d"))));
	}

	public void testVlookup() {
		putRates();
		_cells.put("empty", EMPTY);
		assertText("c", "VLOOKUP(80,t#,2)");
		assertText("c", "VLOOKUP(60,t#,2)");
		assertText("b", "VLOOKUP(60,t#,2,FALSE)");
		assertText("b", "VLOOKUP(60,t#,2,\"FALSE\")");
		assertText("d", "VLOOKUP(1000,t#,2)");
		assertError(ErrorKind.NOT_AVAILABLE, "VLOOKUP(-1,t#,2)");
		assertError(ErrorKind.NOT_AVAILABLE, "VLOOKUP(80,t#,2,FALSE)");
		assertText("h", "VLOOKUP(\"HEAD\",t#,2,FALSE)");
		assertText("h", "VLOOKUP(\"h*\",t#,2,FALSE)");
		assertText("h", "VLOOKUP(\"zzz\",t#,2)");
		assertError(ErrorKind.NOT_AVAILABLE, "VLOOKUP(\"60\",t#,2,FALSE)");
		assertText("a", "VLOOKUP(empty,t#,2,FALSE)");
		assertText("c", "VLOOKUP(60,t#,2.9)");
		assertError(ErrorKind.WRONG_VALUE, "VLOOKUP(60,t#,0)");
		assertError(ErrorKind.WRONG_VALUE, "VLOOKUP(60,t#,-1)");
		assertError(ErrorKind.INVALID_REFERENCE, "VLOOKUP(60,t#,3)");
		assertError(ErrorKind.NOT_AVAILABLE, "VLOOKUP(9,t#,5,FALSE)");
		assertError(ErrorKind.WRONG_VALUE, "VLOOKUP(60,t#,2,\"a\")");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "VLOOKUP(1/0,t#,2)");
		assertError(ErrorKind.INVALID_REFERENCE, "VLOOKUP(1,nothing#,2)");
		_tables.put("g@", new ValueBag(List.of(num("1"))));
		assertError(ErrorKind.WRONG_VALUE, "VLOOKUP(1,g@,1)");
	}

	/**
	 * 関係のないエラーは無視し、選んだセルのエラーは返す。日時でも探せる
	 */
	public void testVlookupErrorsAndDates() {
		_tables.put("t#", new ValueArea(3, 2, List.of(date(2026, 4, 1), num("1"), error(ErrorKind.INVALID_NUMBER),
				num("2"), date(2026, 10, 1), error(ErrorKind.DIVIDE_BY_ZERO))));
		assertNumber("1", "VLOOKUP(DATE(2026,9,30),t#,2)");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "VLOOKUP(DATE(2026,10,1),t#,2,FALSE)");
		// Excel と違う: 日時と数値は合わない
		assertError(ErrorKind.NOT_AVAILABLE, "VLOOKUP(46113,t#,2,FALSE)");
	}

	/**
	 * Excel と違う: 近似一致の範囲が並んでいなければ、どの値を探してもエラー
	 */
	public void testApproximateNeedsOrder() {
		column("t#", num("0"), num("90"), num("60"), num("100"));
		for (String key : List.of("-5", "0", "60", "95", "200")) {
			assertError(ErrorKind.WRONG_VALUE, "VLOOKUP(" + key + ",t#,1)");
			assertError(ErrorKind.WRONG_VALUE, "MATCH(" + key + ",t#)");
			assertError(ErrorKind.WRONG_VALUE, "MATCH(" + key + ",t#,-1)");
		}
		assertEquals("Lookup range is not in ascending order at position 3", ((Value.Error) eval("MATCH(1,t#)")).message());
		assertNumber("3", "MATCH(60,t#,0)");
	}

	public void testMatch() {
		column("e#", num("0"), error(ErrorKind.DIVIDE_BY_ZERO), num("5"));
		assertNumber("3", "MATCH(5,e#)");
		assertNumber("3", "MATCH(5,e#,0)");
		column("d#", num("90"), num("80"), num("80"), num("60"), num("0"));
		assertNumber("3", "MATCH(70,d#,-1)");
		assertNumber("2", "MATCH(80,d#,-1)");
		assertNumber("2", "MATCH(80,d#,-0.5)");
		assertError(ErrorKind.NOT_AVAILABLE, "MATCH(99,d#,-1)");
		column("l#", new Value.Bool(false), new Value.Bool(false), new Value.Bool(true));
		assertNumber("3", "MATCH(TRUE,l#,1)");
		assertNumber("2", "MATCH(FALSE,l#,1)");
		_tables.put("r#", new ValueArea(1, 2, List.of(num("1"), num("2"))));
		assertNumber("2", "MATCH(2,r#,0)");
		_tables.put("q#", new ValueArea(2, 2, List.of(num("1"), num("2"), num("3"), num("4"))));
		assertError(ErrorKind.NOT_AVAILABLE, "MATCH(1,q#,0)");
		putMixed();
		assertNumber("6", "MATCH(\"\",a#,0)");
		assertNumber("3", "MATCH(TRUE,a#,0)");
		assertNumber("11", "MATCH(\"a~*b\",a#,0)");
	}

	public void testIndex() {
		_tables.put("q#", new ValueArea(2, 2, List.of(num("1"), num("2"), num("3"), error(ErrorKind.DIVIDE_BY_ZERO))));
		assertNumber("3", "INDEX(q#,2,1)");
		assertNumber("2", "INDEX(q#,1.9,2.9)");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "INDEX(q#,2,2)");
		assertError(ErrorKind.INVALID_REFERENCE, "INDEX(q#,3,1)");
		assertError(ErrorKind.INVALID_REFERENCE, "INDEX(q#,2)");
		assertError(ErrorKind.WRONG_VALUE, "INDEX(q#,-1,1)");
		assertError(ErrorKind.WRONG_VALUE, "INDEX(q#,0,1)");
		_tables.put("r#", new ValueArea(1, 2, List.of(num("1"), num("2"))));
		assertNumber("2", "INDEX(r#,2)");
		assertNumber("2", "INDEX(r#,1,2)");
		assertNumber("2", "INDEX(r#,0,2)");
		assertError(ErrorKind.INVALID_REFERENCE, "INDEX(r#,2,1)");
		assertError(ErrorKind.INVALID_REFERENCE, "INDEX(r#,3)");
		assertError(ErrorKind.WRONG_VALUE, "INDEX(r#,0)");
		assertError(ErrorKind.WRONG_VALUE, "INDEX(r#,-1)");
		column("c#", num("1"), num("3"));
		assertNumber("3", "INDEX(c#,2)");
		assertNumber("3", "INDEX(c#,MATCH(3,c#,0))");
		column("s#", num("7"));
		assertNumber("7", "INDEX(s#,0)");
	}

}
