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
import com.nissy_ki_chi.picosheet.BookLimits;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Group;
import com.nissy_ki_chi.picosheet.LimitExceededException;
import com.nissy_ki_chi.picosheet.LimitExceededException.Kind;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;
import com.nissy_ki_chi.picosheet.io.JsonWriter;
import com.nissy_ki_chi.picosheet.io.TextReader;
import com.nissy_ki_chi.picosheet.io.XMLReader;

import junit.framework.TestCase;

/**
 * ブックの上限と、式の長さ・深さの上限のテスト(DESIGN.md 3.28)。
 */
public class BookLimitsTest extends TestCase {

	private interface Action {
		void run() throws Exception;
	}

	private static void assertExceeds(Kind kind, long limit, Action action) throws Exception {
		try {
			action.run();
		} catch (LimitExceededException e) {
			assertEquals(kind, e.getKind());
			assertEquals(limit, e.getLimit());
			assertTrue(e.getMessage(), e.getMessage().contains(Long.toString(limit)));
			return;
		}
		fail("No exception: " + kind);
	}

	private static Sheet sheet(BookLimits limits) {
		return new Book("b", limits).addSheet("s");
	}

	private static Sheet cells(long maxCells) {
		return sheet(BookLimits.DEFAULT.withMaxCells(maxCells));
	}

	private static Sheet reads(long maxCellReads) {
		return sheet(BookLimits.DEFAULT.withMaxCellReads(maxCellReads));
	}

	public void testLimitValues() {
		assertSame(BookLimits.DEFAULT, new Book("b").getLimits());
		assertEquals(new BookLimits(1, 2, 3),
				BookLimits.DEFAULT.withMaxCells(1).withMaxCellReads(2).withMaxTextLength(3));
		try {
			BookLimits.DEFAULT.withMaxCells(0);
			fail();
		} catch (IllegalArgumentException e) {
			// 1以上だけを受け付ける
		}
	}

	/**
	 * セルを増やすどの方法でも、上限ちょうどまで入り、超えるとブックが変わらないこと
	 */
	public void testMaxCells() throws Exception {
		Sheet sheet = cells(10);
		Table table = sheet.addTable("t#", 2, 3);
		for (int i = 0; i < 3; i++) {
			sheet.addCell("a" + i);
		}
		assertExceeds(Kind.CELLS, 10, () -> sheet.addTable("u#", 1, 2));
		assertFalse(sheet.tableExists("u#"));
		assertExceeds(Kind.CELLS, 10, () -> table.addRow());
		assertExceeds(Kind.CELLS, 10, () -> table.insertRow(1));
		assertExceeds(Kind.CELLS, 10, () -> table.addColumn());
		assertExceeds(Kind.CELLS, 10, () -> table.insertColumn(1));
		assertEquals(2, table.getRowSize());
		assertEquals(3, table.getColSize());
		sheet.addCell("a3");
		assertExceeds(Kind.CELLS, 10, () -> sheet.addCell("a4"));
		assertExceeds(Kind.CELLS, 10, () -> sheet.getBook().addSheet("s2").addCell("x"));
		assertEquals(10, sheet.getCells().size());
		// すでにあるセルは増えない
		assertSame(sheet.getCell("a3"), sheet.addCell("a3"));
	}

	/**
	 * 消した分だけ、また増やせること
	 */
	public void testCellsAfterDeletion() throws Exception {
		Sheet sheet = cells(10);
		for (int i = 0; i < 50; i++) {
			sheet.addCell("a").setNumberValue(i);
			sheet.deleteCell("a");
			sheet.addTable("t#", 3, 3).deleteRow(1).addRow().deleteColumn(1);
			sheet.deleteTable("t#");
			sheet.getBook().addSheet("s2").addTable("u#", 2, 5);
			sheet.getBook().deleteSheet("s2");
		}
		sheet.addTable("t#", 2, 5);
		assertExceeds(Kind.CELLS, 10, () -> sheet.addCell("a"));
	}

	/**
	 * 読み込みでも上限が効き、大きすぎる表を作ろうとしないこと
	 */
	public void testReaders() throws Exception {
		BookLimits limits = BookLimits.DEFAULT.withMaxCells(4);
		String xml = "<book name=\"b\"><sheet name=\"s\"><table name=\"t#\" row=\"%d\" col=\"%d\"/></sheet></book>";
		assertExceeds(Kind.CELLS, 1_000_000, () -> new XMLReader().read(String.format(xml, 2_000_000_000, 2_000_000_000)));
		assertExceeds(Kind.CELLS, 4, () -> new XMLReader().limits(limits).read(String.format(xml, 5, 1)));
		assertSame(limits, new XMLReader().limits(limits).read(String.format(xml, 2, 2)).getLimits());

		assertExceeds(Kind.CELLS, 4, () -> new TextReader().limits(limits).read("sheet s\na=1\nb=1\nc=1\nd=1\ne=1\n"));
		Book book = new TextReader().limits(limits).read("sheet s\nt# =\n | 1 | RC1*2 |\n");
		assertSame(limits, book.getLimits());
		new TextReader().readValues(book, "sheet s\nt#R1C1:RxC1 =\n | 5 |\n | 6 |\n");
		assertEquals("12", book.getCell("s!t#R2C2").getValueString());
		assertExceeds(Kind.CELLS, 4, () -> new TextReader().readValues(book, "sheet s\nt#R1C1:RxC1 =\n | 7 |\n | 8 |\n | 9 |\n"));
		assertEquals(2, book.getSheet("s").getTable("t#").getRowSize());
		assertEquals("10", book.getCell("s!t#R1C2").getValueString());

		assertExceeds(Kind.CELL_READS, 3, () -> new TextReader().limits(BookLimits.DEFAULT.withMaxCellReads(3))
				.read("sheet s\nt# =\n | 1 | 2 |\nx = SUM(t#)+SUM(t#)\n"));
	}

	/**
	 * 読むセルの数は、再計算ごとに数え、範囲はセルの数だけ、グループとセル1つの参照も数えること
	 */
	public void testMaxCellReads() throws Exception {
		Sheet sheet = reads(10);
		Table table = sheet.addTable("t#", 4, 1);
		Cell x = sheet.addCell("x").setNumberValue(1);
		sheet.addGroup("g@").addCell(x).addCell(table.getCell(1, 1));
		// 4 + 4 + 2 = 10
		Cell sum = sheet.addCell("sum").setFormula("SUM(t#)+SUM(t#RxC1)+SUM(g@)");
		assertEquals("1", sum.getValueString());
		x.setNumberValue(2);
		assertEquals("2", sum.getValueString());
		assertExceeds(Kind.CELL_READS, 10, () -> sum.setFormula("SUM(t#)+SUM(t#RxC1)+SUM(g@)+x"));
	}

	/**
	 * 途中で止めても、入れた値は残り、IFERROR で隠れず、直せば計算し直せること
	 */
	public void testStateAfterLimit() throws Exception {
		Sheet sheet = reads(10);
		Book book = sheet.getBook();
		Table table = sheet.addTable("t#", 4, 1);
		Cell x = table.getCell(1, 1);
		Cell a = sheet.addCell("a").setFormula("IFERROR(SUM(t#),-1)");
		Cell b = sheet.addCell("b").setFormula("IFERROR(SUM(t#),-1)+a");
		book.recalcDisable();
		Cell c = sheet.addCell("c").setFormula("IFERROR(SUM(t#)+b,-1)");
		assertExceeds(Kind.CELL_READS, 10, () -> book.recalcEnable());
		assertTrue(book.isRecalcEnable());
		assertExceeds(Kind.CELL_READS, 10, () -> x.setNumberValue(5));
		assertEquals("5", x.getValueString());
		assertEquals(Cell.CellStatus.REQUIRE_CALCULATION, c.getStatus());
		assertFalse("-1".equals(c.getValueString()));
		for (Cell cell : sheet.getCells()) {
			assertNotSame(Cell.CellStatus.UNDER_CALCULATION, cell.getStatus());
		}
		c.setFormula("b+1");
		book.recalcEnable();
		assertEquals("5", a.getValueString());
		assertEquals("10", b.getValueString());
		assertEquals("11", c.getValueString());
	}

	/**
	 * 循環の計算の途中で止めても、「計算中」のまま残らないこと
	 */
	public void testLimitInLoop() throws Exception {
		Sheet sheet = reads(3);
		sheet.getBook().recalcDisable();
		for (int i = 0; i < 10; i++) {
			sheet.addCell("c" + i).setFormula("c" + (i + 1) % 10 + "+1");
		}
		assertExceeds(Kind.CELL_READS, 3, () -> sheet.getBook().recalcEnable());
		for (Cell cell : sheet.getCells()) {
			assertEquals(Cell.CellStatus.REQUIRE_CALCULATION, cell.getStatus());
		}
	}

	/**
	 * 式を持っていたセルに値を入れたときに止まっても、前の式が残らないこと
	 */
	public void testFormulaReplacedByValue() throws Exception {
		Sheet sheet = reads(4);
		Cell x = sheet.addCell("x").setFormula("1+1");
		sheet.addCell("a").setFormula("x+x");
		sheet.addCell("b").setFormula("x+x");
		sheet.getBook().recalcDisable();
		sheet.addCell("c").setFormula("x+x");
		assertExceeds(Kind.CELL_READS, 4, () -> sheet.getBook().recalcEnable());
		assertExceeds(Kind.CELL_READS, 4, () -> x.setNumberValue(7));
		assertEquals("7", x.getValueString());
		assertTrue(x.getReferences().isEmpty());
		assertEquals(Cell.CellType.NUMBER, x.getCellType());
	}

	/**
	 * 途中で何度も再計算する変更でも、変更は最後まで行うこと
	 */
	public void testStructureIsCompleted() throws Exception {
		Sheet sheet = reads(4);
		Book book = sheet.getBook();
		Table table = sheet.addTable("t#", 2, 1);
		Cell x = sheet.addCell("x").setNumberValue(1);
		Cell y = sheet.addCell("y").setNumberValue(1);
		Group g = sheet.addGroup("g@");
		Group h = sheet.addGroup("h@");
		for (Group group : List.of(g, h)) {
			group.addCells(List.of(x, y, table.getCell(1, 1), table.getCell(2, 1)));
		}
		book.recalcDisable();
		sheet.addCell("a").setFormula("SUM(g@)+SUM(g@)+x+y");
		sheet.addCell("b").setFormula("SUM(h@)+SUM(h@)+x+y");
		assertExceeds(Kind.CELL_READS, 4, () -> book.recalcEnable());

		assertExceeds(Kind.CELL_READS, 4, () -> sheet.deleteTable("t#"));
		assertFalse(sheet.tableExists("t#"));
		assertEquals(2, g.getCells().size());
		assertEquals(2, h.getCells().size());

		assertExceeds(Kind.CELL_READS, 4, () -> sheet.renameCell("x", "z"));
		assertSame(x, sheet.getCell("z"));
		assertEquals("=SUM(g@)+SUM(g@)+z+y", sheet.getCell("a").getFormula());
		assertEquals("=SUM(h@)+SUM(h@)+z+y", sheet.getCell("b").getFormula());

		sheet.addCell("v").setNumberValue(1);
		assertExceeds(Kind.CELL_READS, 4, () -> g.addCells(List.of(sheet.getCell("v"), sheet.addCell("w"))));
		assertEquals(4, g.getCells().size());

		assertExceeds(Kind.CELL_READS, 4, () -> sheet.deleteCell(y));
		assertFalse(g.getCells().contains(y));
		assertFalse(h.getCells().contains(y));
		assertEquals(1, h.getCells().size());

		// 例外を投げたあとも、ふつうに計算できる
		sheet.getCell("a").setFormula("SUM(h@)");
		assertEquals("1", sheet.getCell("a").getValueString());
	}

	public void testMaxTextLength() throws Exception {
		Sheet sheet = sheet(BookLimits.DEFAULT.withMaxTextLength(20));
		Cell x = sheet.addCell("x").setTextValue("a".repeat(100));
		x.setTextValue("aaaaaaaaa");
		Cell y = sheet.addCell("y").setFormula("x&1");
		sheet.addCell("z").setFormula("x&2");
		assertEquals("aaaaaaaaa1", y.getValueString());
		assertExceeds(Kind.TEXT_LENGTH, 20, () -> x.setTextValue("aaaaaaaaaa"));

		// 桁数の多い数値も数える
		Sheet numbers = sheet(BookLimits.DEFAULT.withMaxTextLength(500));
		numbers.setMathContext(MathContext.UNLIMITED);
		numbers.addCell("a").setFormula("10^499+1");
		assertExceeds(Kind.TEXT_LENGTH, 500, () -> numbers.addCell("b").setFormula("10^500+1"));
	}

	/**
	 * 長いエラーの説明も、文字列と同じく数えること。短い説明は数えないこと
	 */
	public void testMaxTextLengthOfErrors() throws Exception {
		Sheet sheet = sheet(BookLimits.DEFAULT.withMaxTextLength(300));
		sheet.addCell("x").setTextValue("a".repeat(150));
		sheet.addCell("e1").setFormula("ERROR(x)");
		assertEquals("a".repeat(150), ((Value.Error) sheet.getCell("e1").getValue()).message());
		sheet.addCell("e2").setFormula("x+1");
		for (int i = 0; i < 10; i++) {
			sheet.addCell("s" + i).setFormula("ERROR(\"" + "b".repeat(100) + "\")");
		}
		assertExceeds(Kind.TEXT_LENGTH, 300, () -> sheet.getCell("x").setTextValue("a".repeat(151)));
	}

	/**
	 * ERROR の説明は、計算で作る文字列と同じ長さまでにすること
	 */
	public void testErrorMessageLength() {
		Sheet sheet = sheet(BookLimits.DEFAULT);
		Cell x = sheet.addCell("x").setTextValue("a".repeat(32767));
		Cell e = sheet.addCell("e").setFormula("ERROR(x)");
		assertEquals(ErrorKind.USER_ERROR, e.getValue().asErrorKind());
		x.setTextValue("a".repeat(32768));
		assertEquals(ErrorKind.WRONG_VALUE, e.getValue().asErrorKind());
	}

	private static Value.Error error(String formula) {
		Cell cell = sheet(BookLimits.DEFAULT).addCell("f").setFormula(formula);
		return cell.getValue() instanceof Value.Error error ? error : null;
	}

	private static void assertTooDeep(String formula) {
		Value.Error error = error(formula);
		assertNotNull(error);
		assertEquals(ErrorKind.INVALID_FORMULA, error.kind());
	}

	/**
	 * 式の長さと深さは、上限ちょうどまで使え、超えると INVALID_FORMULA になること。小さいスタックでも計算できること
	 */
	public void testFormulaSize() throws Exception {
		Throwable[] thrown = { null };
		Thread thread = new Thread(null, () -> {
			assertNull(error("1" + "+1".repeat(500)));
			assertTooDeep("1" + "+1".repeat(501));
			assertNull(error("1" + "%".repeat(500)));
			assertTooDeep("1" + "%".repeat(501));
			assertNull(error("(".repeat(100) + "1" + ")".repeat(100)));
			assertTooDeep("(".repeat(101) + "1" + ")".repeat(101));
			assertNull(error("-".repeat(100) + "1"));
			assertTooDeep("-".repeat(101) + "1");
			assertNull(error("IF(TRUE,".repeat(100) + "1" + ",0)".repeat(100)));
			assertTooDeep("IF(TRUE,".repeat(101) + "1" + ",0)".repeat(101));
			// 入れ子とつながりを組み合わせても、全体の深さで止まる
			assertNull(error("IF(TRUE,".repeat(100) + "1" + "+1+1+1+1,0)".repeat(100)));
			assertTooDeep("(".repeat(90) + "1" + "+1+1+1+1+1+1)".repeat(90));
			assertTooDeep("-".repeat(5000) + "1");
			// 並んでいるだけなら深くならない
			assertNull(error("SUM((1)" + ",(1)".repeat(1000) + ")"));
			assertTooDeep("(".repeat(4000));
		}, "small stack", 512 * 1024);
		thread.setUncaughtExceptionHandler((t, e) -> thrown[0] = e);
		thread.start();
		thread.join();
		if (thrown[0] != null) {
			throw new AssertionError(thrown[0]);
		}

		String sum = "SUM(1" + ",1".repeat(4093) + ")";
		assertEquals(8192, sum.length());
		assertNull(error(sum));
		assertTooDeep(sum + " ");
		assertTrue(error(sum + " ").message().contains("8192"));
	}

	/**
	 * 長さの上限は、値として書いた長い文字列には当てはめないこと。改名で長くなった式も読めなくならないこと
	 */
	public void testLongValueAndRewrittenFormula() throws Exception {
		String text = "a".repeat(10_000);
		Book book = new TextReader().read("sheet s\nx = \"" + text + "\"\ny = -1" + "0".repeat(9_000) + "\n");
		assertEquals(text, book.getCell("s!x").getValueString());
		assertTrue(book.getCell("s!y").getValue().asNumber().compareTo(BigDecimal.ZERO) < 0);

		Sheet sheet = sheet(BookLimits.DEFAULT);
		sheet.addCell("x").setNumberValue(1);
		Cell sum = sheet.addCell("sum").setFormula("SUM(x" + ",x".repeat(4000) + ")");
		sheet.renameCell("x", "long_name");
		assertEquals("4001", sum.getValueString());
		sheet.getBook().setValues(Map.of("s!long_name", 2));
		assertEquals("8002", sum.getValueString());
	}

	/**
	 * 循環参照の説明に書く名前は10個までにし、長い循環でも JSON が大きくならないこと
	 */
	public void testLongLoopMessage() {
		for (int size : new int[] { 10, 11, 2000 }) {
			Sheet sheet = sheet(BookLimits.DEFAULT);
			sheet.getBook().recalcDisable();
			for (int i = 0; i < size; i++) {
				sheet.addCell("c" + i).setFormula("c" + (i + 1) % size + "+1");
			}
			sheet.getBook().recalcEnable();
			for (Cell cell : sheet.getCells()) {
				Value.Error error = (Value.Error) cell.getValue();
				assertEquals(ErrorKind.CIRCULAR_REFERENCE, error.kind());
				assertEquals(size == 10 ? 11 : 12, error.message().split(" -> ").length);
				assertEquals(size > 10, error.message().contains(" -> ... (" + (size - 10) + " more) -> "));
			}
			assertTrue(new JsonWriter().write(sheet.getBook()).length() < size * 600);
		}
	}

}
