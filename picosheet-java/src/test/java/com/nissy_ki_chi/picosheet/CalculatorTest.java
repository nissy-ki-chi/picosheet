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

import com.nissy_ki_chi.picosheet.Cell.CellStatus;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import junit.framework.TestCase;

/**
 * 再計算(DESIGN.md 3.8)のテスト。
 */
public class CalculatorTest extends TestCase {

	private Book _book;
	private Sheet _sheet;

	@Override
	protected void setUp() {
		_book = new Book("calcBook");
		_sheet = _book.addSheet("calcSheet");
	}

	private long retryCount() {
		return _book.getCalculator().retryCount();
	}

	private static void assertNumber(long expected, Cell cell) {
		assertEquals(CellStatus.CALCULATED, cell.getStatus());
		assertEquals(0, BigDecimal.valueOf(expected).compareTo(cell.getValue().asNumber()));
	}

	private static void assertCircular(Cell cell) {
		assertEquals(Cell.CellStatus.CALCULATED, cell.getStatus());
		assertTrue(cell.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.CIRCULAR_REFERENCE, cell.getValue().asErrorKind());
	}

	/**
	 * 行番号の列(一つ上のセル+1)を作り、先頭を変えます。
	 */
	private Cell makeChain(int length) {
		_sheet.addCell("a1").setNumberValue(1);
		for (int i = 2; i <= length; i++) {
			_sheet.addCell("a" + i).setFormula("a" + (i - 1) + "+1");
		}
		return _sheet.getCell("a" + length);
	}

	public void testChainHasNoRetry() {
		Cell last = makeChain(1000);
		long before = retryCount();
		_sheet.getCell("a1").setNumberValue(10);
		assertNumber(1009, last);
		assertEquals(0, retryCount() - before);
	}

	public void testLongChainDoesNotOverflow() {
		// セルの間で再帰を使わないので、長い鎖でも StackOverflowError にならない(#32)
		Cell last = makeChain(100_000);
		_sheet.getCell("a1").setNumberValue(2);
		assertNumber(100_001, last);
	}

	public void testRecalcEnableHasNoRetry() {
		_book.recalcDisable();
		Cell last = makeChain(1000);
		Group group = _sheet.addGroup("all@");
		for (int i = 1; i <= 1000; i++) {
			group.addCell(_sheet.getCell("a" + i));
		}
		Cell sum = _sheet.addCell("total").setFormula("SUM(all@)");
		long before = retryCount();
		_book.recalcEnable();
		assertNumber(1000, last);
		assertNumber(1000L * 1001 / 2, sum);
		assertEquals(0, retryCount() - before);
	}

	public void testDiamondHasNoRetry() {
		Cell a = _sheet.addCell("a").setNumberValue(1);
		Cell b = _sheet.addCell("b").setFormula("a*2");
		Cell c = _sheet.addCell("c").setFormula("a+b");
		_sheet.addGroup("bc@").addCell(b).addCell(c);
		Cell d = _sheet.addCell("d").setFormula("SUM(bc@)+a");
		long before = retryCount();
		a.setNumberValue(5);
		assertNumber(10, b);
		assertNumber(15, c);
		assertNumber(30, d);
		assertEquals(0, retryCount() - before);
	}

	public void testCycleOnlyInReferenceTableIsNotCircular() {
		// 参照の表では循環しているが、A1 は A2 を読まないので循環にならない(Excel と同じ)
		Cell a2 = _sheet.addCell("A2").setNumberValue(0);
		Cell a1 = _sheet.addCell("A1").setFormula("IF(TRUE, 1, A2)");
		a2.setFormula("A1+1");
		assertNumber(1, a1);
		assertNumber(2, a2);

		// 先頭から計算し直しても同じ
		_book.recalcDisable();
		_book.recalcEnable();
		assertNumber(1, a1);
		assertNumber(2, a2);
	}

	public void testCircularCellsAreErrors() {
		Cell a = _sheet.addCell("a").setNumberValue(0);
		Cell b = _sheet.addCell("b").setFormula("a+1");
		Cell outside = _sheet.addCell("outside").setFormula("b*10");
		a.setFormula("b+1");
		assertCircular(a);
		assertCircular(b);
		// 循環の外から読んだセルは、循環参照のエラーを受け取る
		assertCircular(outside);

		// 循環を切ると、計算し直される
		a.setNumberValue(3);
		assertNumber(4, b);
		assertNumber(40, outside);
	}

	public void testSelfReference() {
		Cell a = _sheet.addCell("a").setFormula("a+1");
		assertCircular(a);
	}

	public void testCircularErrorOnlyWhenRead() {
		Cell c3 = _sheet.addCell("C3").setNumberValue(7);
		Cell d3 = _sheet.addCell("D3").setFormula("D3+1");
		assertCircular(d3);
		Cell b1 = _sheet.addCell("B1").setFormula("IF(TRUE, C3, D3)");
		assertNumber(7, b1);
		b1.setFormula("IF(FALSE, C3, D3)");
		assertCircular(b1);
		assertNumber(7, c3);
	}

	/**
	 * 名前のハッシュ値が同じで(Aa と BB)、同じ式を持つセルも、どちらも再計算すること(#36)
	 */
	public void testCellsWithSameNameHash() {
		assertEquals("Aa".hashCode(), "BB".hashCode());
		Book book = new Book("b");
		Sheet sheet = book.addSheet("s");
		Cell x = sheet.addCell("x").setNumberValue(1);
		Cell a = sheet.addCell("Aa").setFormula("x");
		Cell b = sheet.addCell("BB").setFormula("x");
		x.setNumberValue(2);
		assertEquals("2", a.getValueString());
		assertEquals("2", b.getValueString());
		book.recalcDisable();
		x.setNumberValue(3);
		book.recalcEnable();
		assertEquals("3", a.getValueString());
		assertEquals("3", b.getValueString());
		assertEquals(3, sheet.getCells().size());
	}

}
