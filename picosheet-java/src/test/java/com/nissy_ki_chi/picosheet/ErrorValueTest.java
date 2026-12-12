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
import java.util.List;

import com.nissy_ki_chi.picosheet.Cell.CellStatus;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import junit.framework.TestCase;

import com.nissy_ki_chi.picosheet.internal.Formula;

/**
 * エラーの伝え方(DESIGN.md 3.14)のテスト。<br>
 * エラー値が持つ元のセル・理由・位置、伝わり方、関数の例外、エラーのセルの一覧を確かめます。
 */
public class ErrorValueTest extends TestCase {

	private Book _book;
	private Sheet _sheet;

	@Override
	protected void setUp() {
		_book = new Book("errorBook");
		_sheet = _book.addSheet("s");
	}

	private Value.Error errorOf(Cell cell) {
		assertEquals(CellStatus.CALCULATED, cell.getStatus());
		assertTrue("not an error: " + cell.getValue(), cell.getValue() instanceof Value.Error);
		return (Value.Error) cell.getValue();
	}

	// ---- Value.Error そのもの ----

	public void testEqualsComparesKindOnly() {
		Value.Error a = new Value.Error(ErrorKind.DIVIDE_BY_ZERO, "s!a", "one", 1);
		Value.Error b = new Value.Error(ErrorKind.DIVIDE_BY_ZERO, "s!b", "two", 5);
		assertEquals(a, b);
		assertEquals(a.hashCode(), b.hashCode());
		assertEquals(new Value.Error(ErrorKind.DIVIDE_BY_ZERO), a);
		assertFalse(a.equals(new Value.Error(ErrorKind.WRONG_VALUE, "s!a", "one", 1)));
	}

	public void testKindOnlyConstructor() {
		Value.Error error = new Value.Error(ErrorKind.NOT_AVAILABLE);
		assertNull(error.origin());
		assertEquals(-1, error.position());
		assertNotNull(error.message());
		assertFalse(error.message().isEmpty());
	}

	public void testNullMessageBecomesDefault() {
		Value.Error error = new Value.Error(ErrorKind.DIVIDE_BY_ZERO, "s!a", null, 0);
		assertEquals(new Value.Error(ErrorKind.DIVIDE_BY_ZERO).message(), error.message());
	}

	public void testPositionBelowMinusOneIsRejected() {
		try {
			new Value.Error(ErrorKind.WRONG_VALUE, null, null, -2);
			fail();
		} catch (IllegalArgumentException e) {
			// 成功
		}
	}

	// ---- 元のセル・理由・位置 ----

	public void testErrorHasOriginAndPosition() {
		Cell a = _sheet.addCell("a").setFormula("1+1/0");
		Value.Error error = errorOf(a);
		assertEquals(ErrorKind.DIVIDE_BY_ZERO, error.kind());
		assertEquals("s!a", error.origin());
		// 二項演算の位置は、左の被演算子の先頭(DESIGN.md 3.7)
		assertEquals(2, error.position());
	}

	public void testPropagatedErrorKeepsOrigin() {
		_sheet.addCell("a").setFormula("1+1/0");
		Cell b = _sheet.addCell("b").setFormula("10*a");
		Cell c = _sheet.addCell("c").setFormula("SUM(b, 1)");
		for (Cell cell : List.of(b, c)) {
			Value.Error error = errorOf(cell);
			assertEquals(ErrorKind.DIVIDE_BY_ZERO, error.kind());
			assertEquals("s!a", error.origin());
			assertEquals(2, error.position());
		}
	}

	public void testErrorFromOtherSheetKeepsOrigin() {
		Sheet other = _book.addSheet("other");
		other.addCell("x").setFormula("\"a\"+1");
		Cell b = _sheet.addCell("b").setFormula("other!x+1");
		Value.Error error = errorOf(b);
		assertEquals(ErrorKind.WRONG_VALUE, error.kind());
		assertEquals("other!x", error.origin());
		assertEquals(0, error.position());
		assertTrue(error.message(), error.message().contains("\"a\""));
	}

	public void testInvalidFormulaHasPositionAndMessage() {
		Cell a = _sheet.addCell("a").setFormula("1+*1");
		Value.Error error = errorOf(a);
		assertEquals(ErrorKind.INVALID_FORMULA, error.kind());
		assertEquals("s!a", error.origin());
		Formula.Invalid invalid = (Formula.Invalid) a.formula();
		assertEquals(invalid.position(), error.position());
		assertEquals(invalid.message(), error.message());
		assertTrue(error.position() >= 0);
	}

	public void testInvalidFormulaPropagates() {
		_sheet.addCell("a").setFormula("1+*1");
		Cell b = _sheet.addCell("b").setFormula("a+1");
		Value.Error error = errorOf(b);
		assertEquals(ErrorKind.INVALID_FORMULA, error.kind());
		assertEquals("s!a", error.origin());
	}

	public void testUnknownFunction() {
		Cell a = _sheet.addCell("a").setFormula("1+NOSUCH(1)");
		Value.Error error = errorOf(a);
		assertEquals(ErrorKind.UNRECOGNIZED_NAME, error.kind());
		assertEquals(2, error.position());
		assertTrue(error.message(), error.message().contains("NOSUCH"));
	}

	public void testMissingReference() {
		Cell a = _sheet.addCell("a").setFormula("1+nothere");
		Value.Error error = errorOf(a);
		assertEquals(ErrorKind.INVALID_REFERENCE, error.kind());
		assertEquals("s!a", error.origin());
		assertEquals(2, error.position());
		assertTrue(error.message(), error.message().contains("nothere"));
	}

	public void testMissingGroupHasPositionOfReference() {
		Cell a = _sheet.addCell("a").setFormula("1+SUM(g@)");
		Value.Error error = errorOf(a);
		assertEquals(ErrorKind.INVALID_REFERENCE, error.kind());
		// SUM の位置(2)ではなく、見つからないグループの位置
		assertEquals(6, error.position());
		assertTrue(error.message(), error.message().contains("g@"));
	}

	public void testWrongArgumentKindHasPositionOfArgument() {
		_sheet.addTable("t#", 2, 2);
		// ABS は値を受け取る。範囲を書いたら、その引数の位置
		Cell a = _sheet.addCell("a").setFormula("ABS(t#)");
		Value.Error error = errorOf(a);
		assertEquals(ErrorKind.WRONG_VALUE, error.kind());
		assertEquals(4, error.position());
	}

	public void testErrorCaughtByIfErrorDoesNotLeak() {
		Cell a = _sheet.addCell("a").setFormula("IFERROR(1/0, 7)");
		assertEquals(0, new BigDecimal(7).compareTo(a.getValue().asNumber()));
	}

	// ---- 例外を漏らさない ----

	public void testFunctionExceptionBecomesWrongValue() {
		_book.getFunctions().register("BOOM", FunctionSpec.of(ParameterKind.ANY), (args, context) -> {
			throw new IllegalStateException("broken");
		});
		Cell a = _sheet.addCell("a").setFormula("1+BOOM(1)");
		Value.Error error = errorOf(a);
		assertEquals(ErrorKind.WRONG_VALUE, error.kind());
		assertEquals(2, error.position());
		assertTrue(error.message(), error.message().contains("IllegalStateException"));
		assertTrue(error.message(), error.message().contains("broken"));

		// 計算は続けられる
		Cell b = _sheet.addCell("b").setFormula("1+2");
		assertEquals(0, new BigDecimal(3).compareTo(b.getValue().asNumber()));
	}

	public void testFunctionReturningNullBecomesWrongValue() {
		_book.getFunctions().register("NOTHING", FunctionSpec.of(ParameterKind.ANY), (args, context) -> null);
		Cell a = _sheet.addCell("a").setFormula("NOTHING(1)");
		Value.Error error = errorOf(a);
		assertEquals(ErrorKind.WRONG_VALUE, error.kind());
		assertTrue(error.message(), error.message().contains("null"));
	}

	public void testFunctionErrorKeepsItsKind() {
		// 関数が返したエラーは種類を変えず、位置と元のセルを補う
		_book.getFunctions().register("NA", FunctionSpec.of(), (args, context) -> new Value.Error(ErrorKind.NOT_AVAILABLE));
		Cell a = _sheet.addCell("a").setFormula("1+NA()");
		Value.Error error = errorOf(a);
		assertEquals(ErrorKind.NOT_AVAILABLE, error.kind());
		assertEquals("s!a", error.origin());
		assertEquals(2, error.position());
	}

	public void testLazyFunctionStillWaitsForReferencedCell() {
		// 遅延評価の関数の引数で、まだ計算していないセルを読んでも、関数の例外にはならない
		_book.recalcDisable();
		Cell a = _sheet.addCell("a").setFormula("IF(TRUE, IF(TRUE, b, 0), 0)");
		_sheet.addCell("b").setFormula("2+3");
		_book.recalcEnable();
		assertEquals(0, new BigDecimal(5).compareTo(a.getValue().asNumber()));
	}

	public void testTableZeroIndexIsInvalidReference() {
		// TODO #1：行番号・列番号の0は、範囲外と同じく参照のエラーにする
		_sheet.addTable("t#", 2, 2);
		Cell a = _sheet.addCell("a").setFormula("t#R0C1+1");
		assertEquals(ErrorKind.INVALID_REFERENCE, errorOf(a).kind());
		Cell b = _sheet.addCell("b").setFormula("t#R1C0+1");
		assertEquals(ErrorKind.INVALID_REFERENCE, errorOf(b).kind());
		// 行や列の範囲でも同じ。範囲の外の行も参照のエラー
		for (String formula : List.of("SUM(t#RxC0)", "SUM(t#R0Cx)", "SUM(t#R3Cx)")) {
			Cell c = _sheet.addCell("c").setFormula(formula);
			Value.Error error = errorOf(c);
			assertEquals(formula, ErrorKind.INVALID_REFERENCE, error.kind());
			assertEquals(formula, 4, error.position());
		}
	}

	// ---- 循環参照 ----

	public void testCircularReferenceEachCellIsOrigin() {
		Cell a = _sheet.addCell("a").setFormula("b+1");
		Cell b = _sheet.addCell("b").setFormula("a+1");
		Value.Error errorA = errorOf(a);
		Value.Error errorB = errorOf(b);
		assertEquals(ErrorKind.CIRCULAR_REFERENCE, errorA.kind());
		assertEquals(ErrorKind.CIRCULAR_REFERENCE, errorB.kind());
		assertEquals("s!a", errorA.origin());
		assertEquals("s!b", errorB.origin());
		assertTrue(errorA.message(), errorA.message().contains("s!a"));
		assertTrue(errorA.message(), errorA.message().contains("s!b"));

		// 循環の外から参照しているセルには、ふつうのエラーと同じく伝わる
		Cell c = _sheet.addCell("c").setFormula("a*2");
		Value.Error errorC = errorOf(c);
		assertEquals(ErrorKind.CIRCULAR_REFERENCE, errorC.kind());
		assertEquals("s!a", errorC.origin());
	}

	// ---- エラーのセルの一覧(TODO #13) ----

	public void testErrorCellsIncludeCalculationErrors() {
		_sheet.addCell("div").setFormula("1/0");
		_sheet.addCell("ref").setFormula("nothere+1");
		_sheet.addCell("bad").setFormula("1+");
		_sheet.addCell("ok").setFormula("1+1");
		_sheet.addCell("loop").setFormula("loop+1");
		Table table = _sheet.addTable("t#", 1, 2);
		table.getCell(1, 1).setFormula("div+1");

		assertTrue(_sheet.containsErrorCell());
		assertEquals(List.of("s!bad", "s!div", "s!loop", "s!ref", "s!t#R1C1"), names(_sheet.getErrorCells()));
		// 元のセルだけなら、div から伝わったテーブルのセルは入らない
		assertEquals(List.of("s!bad", "s!div", "s!loop", "s!ref"), names(_sheet.getErrorOriginCells()));
	}

	public void testErrorCellsUpdateWhenFixed() {
		Cell a = _sheet.addCell("a").setFormula("1/0");
		_sheet.addCell("b").setFormula("a+1");
		assertEquals(2, _sheet.getErrorCells().size());
		a.setFormula("1/2");
		assertFalse(_sheet.containsErrorCell());
		assertTrue(_sheet.getErrorCells().isEmpty());
	}

	public void testBookErrorCellsCoverAllSheets() {
		Sheet other = _book.addSheet("other");
		other.addCell("x").setFormula("1/0");
		_sheet.addCell("y").setFormula("other!x+1");
		_sheet.addCell("z").setFormula("2");

		assertTrue(_book.containsErrorCell());
		assertEquals(List.of("other!x", "s!y"), names(_book.getErrorCells()));
		assertEquals(List.of("other!x"), names(_book.getErrorOriginCells()));
	}

	public void testRenamedOriginCellKeepsBeingOrigin() {
		_sheet.addCell("a").setFormula("1/0");
		_sheet.renameCell("a", "a2");
		Cell renamed = _sheet.getCell("a2");
		assertEquals("s!a2", errorOf(renamed).origin());
		assertEquals(List.of("s!a2"), names(_sheet.getErrorOriginCells()));
	}

	private static List<String> names(List<Cell> cells) {
		return cells.stream().map(Cell::getFullyQualifiedName).toList();
	}
}
