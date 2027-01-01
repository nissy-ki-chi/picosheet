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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import junit.framework.TestCase;

import com.nissy_ki_chi.picosheet.Argument;
import com.nissy_ki_chi.picosheet.Value;

/**
 * 組み込みの関数(BuiltinFunctions)のテスト。<br>
 * SUM と IF は EvaluatorTest で、関数を呼ぶ仕組みと合わせて確かめている。
 */
public class BuiltinFunctionsTest extends TestCase {

	private static final Value.Error NOT_FOUND = new Value.Error(ErrorKind.INVALID_REFERENCE);

	private final Map<String, Value> _cells = new HashMap<>();
	private final Map<String, Argument> _tables = new HashMap<>();
	/**
	 * 読んだ参照の名前(読んだ順)
	 */
	private final List<String> _reads = new ArrayList<>();

	private final Evaluator.ReferenceLookup _lookup = new Evaluator.ReferenceLookup() {
		@Override
		public Value valueOf(Expr.Reference reference) {
			_reads.add(reference.reference());
			return _cells.getOrDefault(reference.reference(), NOT_FOUND);
		}

		@Override
		public Argument areaOf(Expr.TableReference table) {
			_reads.add(table.tableReference());
			return _tables.getOrDefault(table.tableReference(), new Argument.Single(NOT_FOUND));
		}

		@Override
		public Argument bagOf(Expr.GroupReference group) {
			_reads.add(group.groupReference());
			return new Argument.Single(NOT_FOUND);
		}
	};

	private Value eval(String formula) {
		return eval(formula, MathContext.DECIMAL64);
	}

	private Value eval(String formula, MathContext mc) {
		Formula parsed = FormulaParser.makeFormula(formula);
		assertTrue(formula + " : " + parsed, parsed instanceof Formula.Parsed);
		Evaluator evaluator = new Evaluator(mc, _lookup, FunctionTable.withBuiltins());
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
		assertEquals(formula, new Value.Error(expected), eval(formula));
	}

	/**
	 * 範囲 2行2列のテーブルを用意する(値は行ごとの順)
	 */
	private void putTable(String name, Value v11, Value v12, Value v21, Value v22) {
		_tables.put(name, new ValueArea(2, 2, List.of(v11, v12, v21, v22)));
	}

	private static Value num(String n) {
		return new Value.Numeric(new BigDecimal(n));
	}

	private static Value text(String s) {
		return new Value.Text(s);
	}

	private static Value bool(boolean b) {
		return new Value.Bool(b);
	}

	/**
	 * 古い function パッケージにあった関数と IFERROR・IFNA・CHOOSE が登録されていること
	 */
	public void testRegistered() {
		FunctionTable functions = FunctionTable.withBuiltins();
		for (String name : List.of("SUM", "AVERAGE", "ABS", "INT", "MOD", "SQRT", "PI", "RADIANS", "DEGREES",
				"SIN", "COS", "TAN", "AND", "OR", "NOT", "IF", "IFERROR", "IFNA", "CHOOSE",
				"MAX", "MIN", "COUNT", "COUNTA", "ROUND", "ROUNDUP", "ROUNDDOWN",
				"SUMIF", "COUNTIF", "VLOOKUP", "MATCH", "INDEX", "DATE", "YEAR", "MONTH", "DAY", "EDATE", "EOMONTH",
				"ISBLANK", "ISERROR", "ISNUMBER", "ISDATE", "ERROR")) {
			assertTrue(name, functions.contains(name));
		}
	}

	private void assertUserError(String expectedMessage, String formula) {
		assertError(ErrorKind.USER_ERROR, formula);
		assertEquals(formula, expectedMessage, ((Value.Error) eval(formula)).message());
	}

	/**
	 * ERROR: 引数を & と同じ決まりで文字列にして、説明にする。引数のエラーはそのまま返す
	 */
	public void testError() {
		assertUserError("end is before start", "ERROR(\"end is before start\")");
		assertUserError("code 1.5", "error(\"code \" & 1.50)");
		assertUserError("1.5", "ERROR(1.50)");
		assertUserError("TRUE", "ERROR(TRUE)");
		assertUserError("2026-12-31T00:00:00.000", "ERROR(DATE \"2026-12-31\")");
		assertUserError("Error raised by the formula", "ERROR(\"\")");
		assertEquals(4, ((Value.Error) eval("1 + ERROR(\"a\")")).position());
		assertError(ErrorKind.DIVIDE_BY_ZERO, "ERROR(1/0)");
		assertError(ErrorKind.WRONG_VALUE, "ERROR()");
		assertError(ErrorKind.WRONG_VALUE, "ERROR(\"a\",\"b\")");
		putTable("t#", num("1"), num("2"), num("3"), num("4"));
		assertError(ErrorKind.WRONG_VALUE, "ERROR(t#)");
	}

	/**
	 * ERROR のエラーは、ほかのエラーと同じに扱う。使わない IF の側では起きない
	 */
	public void testErrorIsHandledLikeOthers() {
		assertUserError("a", "ERROR(\"a\") + ERROR(\"b\")");
		assertUserError("a", "SUM(1, ERROR(\"a\"))");
		assertUserError("a", "IFNA(ERROR(\"a\"), 1)");
		assertNumber("1", "IFERROR(ERROR(\"a\"), 1)");
		assertBool(true, "ISERROR(ERROR(\"a\"))");
		assertNumber("1", "COUNT(ERROR(\"a\"), 5)");
		assertNumber("1", "IF(TRUE, 1, ERROR(\"a\"))");
	}

	/**
	 * AVERAGE: 数える値は SUM と同じ。数えた値がなければ #DIV/0!
	 */
	public void testAverage() {
		assertNumber("2", "AVERAGE(1,2,3)");
		assertNumber("1.5", "AVERAGE(1,2)");
		assertNumber("1", "AVERAGE(\"1\",TRUE)");
		assertError(ErrorKind.WRONG_VALUE, "AVERAGE(\"a\")");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "AVERAGE(1/0,1)");
		assertError(ErrorKind.WRONG_VALUE, "AVERAGE()");
		// 範囲の中は数値だけを数える
		putTable("t#", num("1"), text("2"), bool(true), new Value.Empty());
		assertNumber("1", "AVERAGE(t#)");
		assertNumber("2", "AVERAGE(t#,3)");
		putTable("s#", text("a"), text("b"), bool(true), new Value.Empty());
		assertError(ErrorKind.DIVIDE_BY_ZERO, "AVERAGE(s#)");
		// セル1つの参照も範囲として扱う
		_cells.put("b", bool(true));
		assertError(ErrorKind.DIVIDE_BY_ZERO, "AVERAGE(b)");
	}

	private static Value date(int month, int day) {
		return new Value.DateTime(LocalDateTime.of(2026, month, day, 0, 0));
	}

	/**
	 * SUM・AVERAGE: 範囲の中の日時は無視し、直接書いた日時は #VALUE!
	 */
	public void testSumAndAverageWithDateTime() {
		putTable("t#", num("10"), date(5, 1), num("20"), date(6, 1));
		assertNumber("30", "SUM(t#)");
		assertNumber("15", "AVERAGE(t#)");
		assertError(ErrorKind.WRONG_VALUE, "SUM(DATE \"2026-05-01\")");
	}

	/**
	 * MAX・MIN: 数値
	 */
	public void testMaxAndMin() {
		assertNumber("3", "MAX(1,3,2)");
		assertNumber("1", "MIN(3,1,2)");
		assertNumber("-1", "MAX(-3,-1)");
		assertNumber("5", "MAX(\"5\",TRUE)");
		assertNumber("1", "MIN(\"5\",TRUE)");
		assertError(ErrorKind.WRONG_VALUE, "MAX(\"a\",1)");
		assertError(ErrorKind.WRONG_VALUE, "MAX()");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "MIN(1,1/0)");
		// 範囲の中の文字列・論理値・空は無視する
		putTable("t#", num("-5"), text("100"), bool(true), new Value.Empty());
		assertNumber("-5", "MAX(t#)");
		assertNumber("-5", "MIN(t#)");
		// 比べる値がなければ 0
		putTable("s#", text("a"), text("b"), bool(true), new Value.Empty());
		assertNumber("0", "MAX(s#)");
		assertNumber("0", "MIN(s#)");
		// 範囲の中のエラーは結果になる
		putTable("e#", num("1"), new Value.Error(ErrorKind.INVALID_NUMBER), num("2"), num("3"));
		assertError(ErrorKind.INVALID_NUMBER, "MAX(e#)");
		// IF が返した空は無視する
		_cells.put("empty", new Value.Empty());
		assertNumber("-1", "MAX(-1,IF(TRUE,empty))");
	}

	/**
	 * MAX・MIN: 日時だけなら日時を返し、数値と混ざれば #VALUE!
	 */
	public void testMaxAndMinWithDateTime() {
		putTable("d#", date(5, 1), date(7, 1), new Value.Empty(), text("未定"));
		assertEquals(date(7, 1), eval("MAX(d#)"));
		assertEquals(date(5, 1), eval("MIN(d#)"));
		assertEquals(date(8, 1), eval("MAX(d#,DATE \"2026-08-01\")"));
		putTable("m#", date(5, 1), num("1"), new Value.Empty(), new Value.Empty());
		for (String formula : List.of("MAX(m#)", "MIN(m#)", "MAX(d#,1)")) {
			Value value = eval(formula);
			assertTrue(formula + " : " + value, value instanceof Value.Error);
			assertEquals(formula, ErrorKind.WRONG_VALUE, value.asErrorKind());
		}
	}

	/**
	 * COUNT: 数値と日時を数え、エラーは無視する
	 */
	public void testCount() {
		assertNumber("3", "COUNT(1,\"2\",TRUE,\"a\")");
		assertNumber("1", "COUNT(1/0,5)");
		assertNumber("1", "COUNT(DATE \"2026-05-01\")");
		assertError(ErrorKind.WRONG_VALUE, "COUNT()");
		putTable("t#", num("1"), text("2"), bool(true), date(5, 1));
		assertNumber("2", "COUNT(t#)");
		putTable("e#", num("1"), new Value.Error(ErrorKind.INVALID_NUMBER), new Value.Empty(), num("0"));
		assertNumber("2", "COUNT(e#)");
		assertNumber("4", "COUNT(t#,e#)");
		// 見つからない範囲もエラーの値1つなので数えない(Excel と同じ)
		assertNumber("0", "COUNT(nothing#)");
		_cells.put("empty", new Value.Empty());
		assertNumber("0", "COUNT(empty,IF(TRUE,empty))");
	}

	/**
	 * COUNTA: 空でない値を数える。エラーと長さ0の文字列も数える
	 */
	public void testCountA() {
		assertNumber("4", "COUNTA(1,\"\",TRUE,1/0)");
		putTable("t#", num("1"), text(""), new Value.Error(ErrorKind.INVALID_NUMBER), new Value.Empty());
		assertNumber("3", "COUNTA(t#)");
		assertNumber("1", "COUNTA(nothing#)");
		_cells.put("empty", new Value.Empty());
		assertNumber("0", "COUNTA(empty,IF(TRUE,empty))");
	}

	/**
	 * ROUND: 0から遠いほうへの四捨五入。シートの丸め方は使わない
	 */
	public void testRound() {
		assertNumber("3", "ROUND(2.5,0)");
		assertNumber("-3", "ROUND(-2.5,0)");
		assertNumber("2.35", "ROUND(2.345,2)");
		assertNumber("1.01", "ROUND(1.005,2)");
		assertNumber("2.3", "ROUND(2.345,1.9)");
		assertNumber("2", "ROUND(2.345,-0.9)");
		assertNumber("1", "ROUND(0.7,-0.5)");
		assertNumber("1200", "ROUND(1234,-2)");
		assertNumber("100", "ROUND(50,-2)");
		assertNumber("0", "ROUND(49,-2)");
		assertNumber("0", "ROUND(99,-3)");
		assertNumber("0", "ROUND(99,-4)");
		assertNumber("2", "ROUND(\"1.5\",FALSE)");
		assertError(ErrorKind.WRONG_VALUE, "ROUND(1.5)");
		assertError(ErrorKind.WRONG_VALUE, "ROUND(\"a\",0)");
		assertError(ErrorKind.WRONG_VALUE, "ROUND(1,\"a\")");
		assertError(ErrorKind.WRONG_VALUE, "ROUND(DATE \"2026-05-01\",0)");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "ROUND(1/0,0)");
		// 指数表記にならない
		assertText("1200", "\"\"&ROUND(1234,-2)");
		assertEquals("1200", ((Value.Numeric) eval("ROUND(1234,-2)")).value().toString());
	}

	/**
	 * ROUNDUP は0から遠いほうへ、ROUNDDOWN は0に近いほうへ丸める
	 */
	public void testRoundUpAndDown() {
		assertNumber("3", "ROUNDUP(2.1,0)");
		assertNumber("-3", "ROUNDUP(-2.1,0)");
		assertNumber("2", "ROUNDUP(2,0)");
		assertNumber("1300", "ROUNDUP(1201,-2)");
		assertNumber("100000", "ROUNDUP(1,-5)");
		assertNumber("-100000", "ROUNDUP(-1,-5)");
		assertNumber("0", "ROUNDUP(0,-5)");
		assertNumber("1", "ROUNDUP(0.3,-0.5)");
		assertNumber("2", "ROUNDDOWN(2.9,0)");
		assertNumber("-2", "ROUNDDOWN(-2.9,0)");
		assertNumber("2.34", "ROUNDDOWN(2.349,2)");
		assertNumber("1200", "ROUNDDOWN(1299,-2)");
		assertNumber("0", "ROUNDDOWN(99,-5)");
	}

	/**
	 * 極端な桁数でも、時間とメモリーを使いすぎない
	 */
	public void testRoundWithExtremeDigits() {
		assertNumber("1.5", "ROUND(1.5,1000000000)");
		assertNumber("1.5", "ROUND(1.5,10^30)");
		assertNumber("0", "ROUND(1.5,-1000000000)");
		assertNumber("0", "ROUNDDOWN(1.5,-(10^30))");
		assertNumber("1E308", "ROUNDUP(1.5,-308)");
		assertError(ErrorKind.INVALID_NUMBER, "ROUNDUP(1.5,-309)");
		assertError(ErrorKind.INVALID_NUMBER, "ROUNDUP(1.5,-(10^30))");
	}

	/**
	 * ABS と INT
	 */
	public void testAbsAndInt() {
		assertNumber("2.5", "ABS(-2.5)");
		assertNumber("3", "ABS(\"-3\")");
		assertError(ErrorKind.WRONG_VALUE, "ABS(\"a\")");
		assertNumber("2", "INT(2.7)");
		assertNumber("-3", "INT(-2.3)");
		// 古い INT は MathContext(1) で丸めていたので 20 になっていた
		assertNumber("25", "INT(25)");
		assertNumber("1", "INT(TRUE)");
		// 値の位置に範囲は渡せない
		putTable("t#", num("1"), num("2"), num("3"), num("4"));
		assertError(ErrorKind.WRONG_VALUE, "ABS(t#)");
		// セル1つの参照は値1つになる
		_cells.put("n", num("-4"));
		assertNumber("4", "ABS(n)");
		assertError(ErrorKind.WRONG_VALUE, "ABS(1,2)");
	}

	/**
	 * MOD: 結果の符号は除数と同じ(Excel と同じ)
	 */
	public void testMod() {
		assertNumber("1", "MOD(3,2)");
		assertNumber("1", "MOD(-3,2)");
		assertNumber("-1", "MOD(3,-2)");
		assertNumber("-1", "MOD(-3,-2)");
		assertNumber("1.5", "MOD(5.5,2)");
		assertNumber("0", "MOD(6,3)");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "MOD(1,0)");
		assertError(ErrorKind.WRONG_VALUE, "MOD(1)");
	}

	/**
	 * SQRT・PI・RADIANS・DEGREES は BigDecimal で計算する
	 */
	public void testSqrtAndPi() {
		assertNumber("4", "SQRT(16)");
		assertNumber("0", "SQRT(0)");
		assertNumber("1.414213562373095", "SQRT(2)");
		assertError(ErrorKind.INVALID_NUMBER, "SQRT(-1)");
		assertNumber("3.141592653589793", "PI()");
		assertError(ErrorKind.WRONG_VALUE, "PI(1)");
		assertNumber("3.141592653589793", "RADIANS(180)");
		assertNumber("180", "DEGREES(PI())");
		assertNumber("57.29577951308232", "DEGREES(1)");
	}

	/**
	 * SIN・COS・TAN は double で計算する
	 */
	public void testTrigonometry() {
		assertNumber("0", "SIN(0)");
		assertNumber("1", "COS(0)");
		assertNumber("0", "TAN(0)");
		assertNumber("1", "SIN(PI()/2)");
		assertError(ErrorKind.WRONG_VALUE, "COS(\"a\")");
	}

	/**
	 * MathContext の精度が0(無制限)で割り切れない場合は #NUM!(演算子と同じ)
	 */
	public void testUnlimitedMathContext() {
		assertEquals(new Value.Error(ErrorKind.INVALID_NUMBER), eval("SQRT(2)", MathContext.UNLIMITED));
		assertEquals(new Value.Error(ErrorKind.INVALID_NUMBER), eval("AVERAGE(1,1,2)", MathContext.UNLIMITED));
		Value value = eval("AVERAGE(1,2)", MathContext.UNLIMITED);
		assertEquals(0, new BigDecimal("1.5").compareTo(((Value.Numeric) value).value()));
	}

	/**
	 * AND・OR: 直接書いた値は論理値に変換し、範囲の中は論理値と数値だけを見る
	 */
	public void testAndOr() {
		assertBool(true, "AND(TRUE,TRUE)");
		assertBool(false, "AND(TRUE,FALSE)");
		assertBool(false, "AND(1,0)");
		assertBool(false, "OR(FALSE,0)");
		assertBool(true, "OR(FALSE,2)");
		assertBool(true, "AND(\"true\")");
		assertError(ErrorKind.WRONG_VALUE, "AND(\"a\")");
		assertError(ErrorKind.WRONG_VALUE, "AND()");
		// Excel で確かめた(DESIGN.md 2.6): 結果が決まっても後ろの引数を計算する
		assertError(ErrorKind.DIVIDE_BY_ZERO, "AND(FALSE,1/0)");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "OR(TRUE,1/0)");
		// 範囲の中の文字列と空は無視する
		putTable("t#", bool(true), text("x"), new Value.Empty(), num("1"));
		assertBool(true, "AND(t#)");
		assertBool(false, "AND(t#,FALSE)");
		putTable("s#", text("TRUE"), text("x"), new Value.Empty(), new Value.Empty());
		assertError(ErrorKind.WRONG_VALUE, "OR(s#)");
		// セル1つの参照も範囲として扱う
		_cells.put("b", bool(true));
		_cells.put("s", text("TRUE"));
		assertBool(true, "AND(b)");
		assertError(ErrorKind.WRONG_VALUE, "AND(s)");
	}

	/**
	 * NOT
	 */
	public void testNot() {
		assertBool(false, "NOT(TRUE)");
		assertBool(true, "NOT(0)");
		assertBool(false, "NOT(\"true\")");
		assertError(ErrorKind.WRONG_VALUE, "NOT(\"a\")");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "NOT(1/0)");
		putTable("t#", bool(true), bool(true), bool(true), bool(true));
		assertError(ErrorKind.WRONG_VALUE, "NOT(t#)");
	}

	/**
	 * IFERROR と IFNA: エラーのときだけ2つめの引数を計算する
	 */
	public void testIfError() {
		_cells.put("na", new Value.Error(ErrorKind.NOT_AVAILABLE));
		assertNumber("9", "IFERROR(1/0,9)");
		assertNumber("9", "IFERROR(na,9)");
		assertNumber("1", "IFERROR(1,1/0)");
		assertText("a", "IFERROR(\"a\",9)");
		assertNumber("9", "IFNA(na,9)");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "IFNA(1/0,9)");
		assertNumber("1", "IFNA(1,1/0)");
		assertError(ErrorKind.WRONG_VALUE, "IFERROR(1)");
		assertError(ErrorKind.WRONG_VALUE, "IFNA(1,2,3)");
		// 使わない側の引数は読まない
		_cells.put("x", num("1"));
		_cells.put("y", num("2"));
		_reads.clear();
		assertNumber("1", "IFERROR(x,y)");
		assertEquals(List.of("x"), _reads);
	}

	/**
	 * CHOOSE: 番号の小数部分は切り捨て、選んだ値だけを計算する
	 */
	public void testChoose() {
		assertText("b", "CHOOSE(2,\"a\",\"b\",\"c\")");
		assertText("b", "CHOOSE(2.9,\"a\",\"b\",\"c\")");
		assertText("a", "CHOOSE(\"1\",\"a\")");
		assertText("a", "CHOOSE(TRUE,\"a\")");
		assertError(ErrorKind.WRONG_VALUE, "CHOOSE(0,\"a\",\"b\")");
		assertError(ErrorKind.WRONG_VALUE, "CHOOSE(0.5,\"a\",\"b\")");
		assertError(ErrorKind.WRONG_VALUE, "CHOOSE(3,\"a\",\"b\")");
		assertError(ErrorKind.WRONG_VALUE, "CHOOSE(\"x\",\"a\")");
		assertError(ErrorKind.DIVIDE_BY_ZERO, "CHOOSE(1/0,\"a\")");
		assertError(ErrorKind.WRONG_VALUE, "CHOOSE(1)");
		assertText("a", "CHOOSE(1,\"a\",1/0)");
		_cells.put("x", num("1"));
		_cells.put("y", num("2"));
		_reads.clear();
		assertNumber("2", "CHOOSE(2,x,y)");
		assertEquals(List.of("y"), _reads);
	}

}
