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

import java.util.Random;
import java.util.stream.Collectors;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.io.TextReadException;
import com.nissy_ki_chi.picosheet.io.TextReader;
import com.nissy_ki_chi.picosheet.io.TextWriter;

import junit.framework.TestCase;

/**
 * 入力ファイルでテーブルを丸ごと書く読み込みのテスト(#53、DESIGN.md 5.14)。
 */
public class TableInputTest extends TestCase {

	/**
	 * 品名、数量、単価が入力で、金額、累計が式。最後の列は備考
	 */
	private static final String INVOICE = """
			items# =
			  | "a" | 1 | 10 | RC2 * RC3 | SUM(R1C4:RC4) | "memo" |
			total = SUM(items#RxC4)
			count = COUNT(items#RxC2)
			""";

	private static Book read(String text) throws TextReadException {
		return new TextReader().read(text);
	}

	private static Book read(String definition, String input) throws TextReadException {
		Book book = read(definition);
		new TextReader().readValues(book, input);
		return book;
	}

	private static String value(Book book, String name) {
		return book.getCell("Sheet1!" + name).getValueString();
	}

	private static Table table(Book book, String name) {
		return book.getSheet("Sheet1").getTable(name);
	}

	/**
	 * 誤りが expected と同じで、ブックが何も変わらないこと
	 */
	private static void assertProblems(String definition, String input, String... expected) throws Exception {
		Book book = read(definition);
		String before = new TextWriter().write(book);
		try {
			new TextReader().readValues(book, input);
		} catch (TextReadException e) {
			assertEquals(String.join("\n", expected), e.getProblems().stream()
					.map(p -> p.line() + ":" + p.column() + " " + p.message()).collect(Collectors.joining("\n")));
			assertEquals(before, new TextWriter().write(book));
			return;
		}
		fail("TextReadException が発生しなかった: " + input);
	}

	/**
	 * 行が足りなければ、式を写しながら足すこと。値は写さず、範囲とテーブル全体の参照に新しい行が入ること
	 */
	public void testAddRows() throws TextReadException {
		Book book = read(INVOICE, """
				items#R1C1:RxC3 =
				  | "x" | 2 | 1,000 |
				  | "y" | 3 | 20    |
				  | "z" |   | 5     |
				  | "w" | 4 | 5     |
				""");
		Table items = table(book, "items#");
		assertEquals(4, items.getRowSize());
		assertEquals("2080", value(book, "total"));
		assertEquals("3", value(book, "count"));
		assertEquals("2060", value(book, "items#R2C5"));
		assertEquals("2080", value(book, "items#R4C5"));
		assertEquals("=RC2 * RC3", items.getCell(4, 4).getFormula());
		assertEquals("=SUM(R1C4:RC4)", items.getCell(4, 5).getFormula());
		assertEquals("memo", value(book, "items#R1C6"));
		assertEquals(new Value.Empty(), items.getCell(2, 6).getValue());
		assertEquals(new Value.Empty(), items.getCell(3, 2).getValue());
		// 足した行の値を変えても、再計算される
		book.getCell("Sheet1!items#R3C2").setNumberValue(10);
		assertEquals("2130", value(book, "total"));
		assertEquals("2130", value(book, "items#R4C5"));
	}

	/**
	 * 行のほうが少なければ、残りの行の、書いた列だけを空にすること。行は消さないこと
	 */
	public void testFewerRows() throws TextReadException {
		Book book = read(INVOICE, "items#R1C1:RxC3 =\n | \"x\" | 2 | 10 |\n | \"y\" | 3 | 20 |\n | \"z\" | 4 | 30 |\n"
				+ "items#R2C6 = \"kept\"\n");
		new TextReader().readValues(book, "items#R1C1:RxC3 =\n | \"n\" | 5 | 10 |\n");
		assertEquals(3, table(book, "items#").getRowSize());
		assertEquals("50", value(book, "total"));
		assertEquals("1", value(book, "count"));
		assertEquals(new Value.Empty(), book.getCell("Sheet1!items#R2C1").getValue());
		assertEquals("kept", value(book, "items#R2C6"));
		// もう一度行が増えても、写した式がそのまま使える
		new TextReader().readValues(book, "items#R1C1:RxC3 =\n | \"n\" | 5 | 10 |\n | | 1 | 1 |\n | | 1 | 1 |\n | | 1 | 1 |\n | | 1 | 1 |\n");
		assertEquals("54", value(book, "items#R5C5"));
	}

	/**
	 * 全部の列を書けること。同じ入力を2回読んでも結果が変わらないこと
	 */
	public void testWholeTable() throws TextReadException {
		for (String left : new String[] { "t#", "t#R1C1:RxCx", "t#R1C1:RxC2" }) {
			Book book = read("t# =\n | 1 | 2 |\nsum = SUM(t#)\n");
			for (int i = 0; i < 2; i++) {
				new TextReader().readValues(book, left + " =\n | 1 | 2 |\n | 3 | 4 |\n");
				assertEquals("10", value(book, "sum"));
				assertEquals(2, table(book, "t#").getRowSize());
			}
		}
	}

	/**
	 * 列を分けて書けること。1セルずつの書き方と組み合わせられ、書く順番は自由なこと。短いほうの残りは空になること
	 */
	public void testSeparateColumns() throws TextReadException {
		Book book = read(INVOICE, """
				items#R3C6 = "third"
				items#R1C3:RxC3 =
				  | 10 |
				  | 20 |
				items#R1C1:RxC2 =
				  | "x" | 1 |
				  | "y" | 2 |
				  | "z" | 3 |
				""");
		assertEquals("50", value(book, "total"));
		assertEquals("third", value(book, "items#R3C6"));
		assertEquals(new Value.Empty(), book.getCell("Sheet1!items#R3C3").getValue());
	}

	/**
	 * 1つ上の行とほかのテーブルを指す式も写せること。ほかのテーブルへの番号だけの参照は、誤りにしないこと
	 */
	public void testCopiedReferences() throws TextReadException {
		Book book = read("""
				rate# =
				  | 5 |
				  | 7 |
				t# =
				  | 1 | RC1 |
				  | 2 | R[-1]C2 + RC1 * rate#R2C1 + SUM(t#R1C1:RC1) + R1C1 |
				""", "t#R1C1:RxC1 =\n | 1 |\n | 2 |\n | 3 |\n");
		assertEquals("=R[-1]C2 + RC1 * rate#R2C1 + SUM(t#R1C1:RC1) + R1C1", table(book, "t#").getCell(3, 2).getFormula());
		// 2行目は 1+14+3+1=19、3行目は 19+21+6+1=47
		assertEquals("47", value(book, "t#R3C2"));
	}

	/**
	 * 番号だけで自分の行を指す式は、写さずに誤りにすること。行を足さないなら、そのまま使えること
	 */
	public void testFixedReferences() throws Exception {
		String input = "t#R1C1:RxC1 =\n | 1 |\n | 2 |\n";
		for (String reference : new String[] { "R1C1", "t#R1C1", "Sheet1!t#R1C1", "SUM(R1C1:R1C1)", "SUM(t#R1C1:R1C1)" }) {
			String name = reference.replaceAll("SUM\\(|\\)", "");
			assertProblems("t# =\n | 1 | " + reference + " |\n", input, "1:1 Sheet1!t#R1C1:RxC1: Cannot copy the formula of t#R1C2"
					+ " to new rows: '" + name + "' always means row 1; write 'RC' for the same row");
		}
		assertEquals("5", value(read("t# =\n | 1 | R1C1 |\n", "t#R1C1:RxC1 =\n | 5 |\n"), "t#R1C2"));
		assertEquals("3", value(read("t# =\n | 1 | SUM(t#RxC1) |\n", input), "t#R2C2"));
	}

	/**
	 * 形式の誤りを、すべて位置を付けて知らせること
	 */
	public void testFormatProblems() throws Exception {
		assertProblems(INVOICE, """
				items#R2C1:RxC3 =
				  | 1 | 2 | 3 |
				items#R1C1:R2C3 =
				  | 1 | 2 | 3 |
				items#R1C3:RxC1 =
				  | 1 |
				items#R1C1:RxC2 =
				  | 1 | 2 + 3 |
				  | (4) | 1,,0 |
				u#R1C1:RxC2 =
				  | 1 |
				items#R1C3:RxC4 =
				  | 1 | 2 |
				  | 1 + 1 | 2 | [label = "x"]
				items#R1C6:RxC6 =
				items#R0C1:RxC3 =
				  | 1 | 2 | 3 |
				""",
				"1:1 A table range in input values must be 'R1C1:RxCn': from row 1 to row x",
				"3:1 A table range in input values must be 'R1C1:RxCn': from row 1 to row x",
				"5:1 The last column must not be before the first column",
				"8:9 Expected a value but found a formula. Write a number, \"text\", TRUE, FALSE, DATE \"...\" or DATETIME \"...\"",
				"9:5 Expected a value but found a formula. Write a number, \"text\", TRUE, FALSE, DATE \"...\" or DATETIME \"...\"",
				"9:12 A comma in a number must be between two digits",
				"11:3 Expected 2 columns but found 1",
				"14:5 Expected a value but found a formula. Write a number, \"text\", TRUE, FALSE, DATE \"...\" or DATETIME \"...\"",
				"14:17 Attributes cannot be written in input values",
				"15:1 A table needs at least one row",
				"16:1 Row and column numbers start at 1, without leading zeros");
	}

	/**
	 * 同じ列を2回書いたら誤りにすること。1セルずつの書き方とも、書く順番に関係なく重ねられないこと
	 */
	public void testDuplicates() throws Exception {
		assertProblems(INVOICE, "items#R1C1:RxC2 =\n | 1 | 2 |\nitems#R1C2:RxC3 =\n | 1 | 2 |\nitems#R9C1 = 1\n",
				"3:1 Column 2 of 'items#' is already specified", "5:1 'items#R9C1' is already specified");
		assertProblems(INVOICE, "items#R1C2 = 1\nitems#R1C1:RxC2 =\n | 1 | 2 |\n",
				"2:1 'items#R1C2' is already specified");
		assertProblems(INVOICE, "items#R1C1:RxC2 =\n | 1 | 2 |\nitems#R1C1:RxC2 =\n | 1 | 2 |\n",
				"3:1 Column 1 of 'items#' is already specified");
	}

	/**
	 * ないテーブル、列の数の違い、式の入ったセルを、すべて知らせること
	 */
	public void testTableProblems() throws Exception {
		assertProblems(INVOICE + "u# =\n | 1 |\n | total |\n", """
				none# =
				  | 1 |
				items# =
				  | 1 | 2 |
				u#R1C1:RxC2 =
				  | 1 | 2 |
				total = 1
				""",
				"1:1 Sheet1!none#: No such table",
				"3:1 Sheet1!items#: Expected 6 columns but found 2",
				"5:1 Sheet1!u#R1C1:RxC2: The table has only 1 columns",
				"7:1 Sheet1!total: Cell has the formula '=SUM(items#RxC4)', so a value cannot be put in it");
		assertProblems(INVOICE + "u# =\n | 1 |\n | total |\n", """
				items#R1C3:RxC5 =
				  | 1 | 2 | 3 |
				  | 1 | 2 | 3 |
				u# =
				  | 1 |
				""",
				"2:9 Sheet1!items#R1C4: Cell has the formula '=RC2 * RC3', so a value cannot be put in it",
				"2:13 Sheet1!items#R1C5: Cell has the formula '=SUM(R1C4:RC4)', so a value cannot be put in it",
				"4:1 Sheet1!u#: Cannot clear u#R2C1: it has the formula '=total'");
		assertProblems(INVOICE, """
				items#R1C1:RxC1 =
				  | 1 |
				  | 2 |
				items#R2C4 = 1
				items#R3C6 = 1
				items#R2C7 = 1
				""",
				"4:1 Sheet1!items#R2C4: Cell has the formula '=RC2 * RC3', so a value cannot be put in it",
				"5:1 Sheet1!items#R3C6: No such cell",
				"6:1 Sheet1!items#R2C7: No such cell");
	}

	/**
	 * 定義では、範囲を付けた書き方は誤りにすること
	 */
	public void testRangeInDefinition() {
		try {
			read("t#R1C1:RxC2 =\n | 1 | 2 |\n");
			fail();
		} catch (TextReadException e) {
			assertEquals("line 1, column 1: A table range can only be written in input values", e.getMessage());
		}
	}

	/**
	 * 再計算を止めている間は、行と値と式を入れるだけにすること
	 */
	public void testWhileRecalcDisabled() throws TextReadException {
		Book book = read(INVOICE);
		book.recalcDisable();
		new TextReader().readValues(book, "items#R1C1:RxC3 =\n | \"x\" | 2 | 10 |\n | \"y\" | 3 | 20 |\n");
		assertEquals("10", value(book, "total"));
		assertEquals("20", value(book, "items#R2C3"));
		book.recalcEnable();
		assertEquals("80", value(book, "total"));
	}

	/**
	 * 数値は、足した行でもシートの精度で丸めること
	 */
	public void testPrecision() throws TextReadException {
		Book book = read("sheet Sheet1 [precision = 3]\nt# =\n | 1 |\n", "t# =\n | 1.2345 |\n | 9.8765 |\n");
		assertEquals("1.23", value(book, "t#R1C1"));
		assertEquals("9.88", value(book, "t#R2C1"));
	}

	/**
	 * 行がたくさんあっても、読めること
	 */
	public void testManyRows() throws TextReadException {
		StringBuilder input = new StringBuilder("items#R1C1:RxC3 =\n");
		for (int row = 1; row <= 20000; row++) {
			input.append("| \"x\" | 1 | ").append(row).append(" |\n");
		}
		Book book = read("items# =\n | | | | RC2 * RC3 |\ntotal = SUM(items#RxC4)\n", input.toString());
		assertEquals("200010000", value(book, "total"));
	}

	/**
	 * 行を足したブックが、同じ行を最初から定義に書いたブックと、いつも同じになること
	 */
	public void testSameAsDefinition() throws Exception {
		String formulas = " RC1 * RC2 | SUM(R1C3:RC3) | IF(ISBLANK(RC1), 0, t#RC3 + base) |";
		for (int seed = 0; seed < 200; seed++) {
			Random random = new Random(seed);
			String tail = "base = 7\nsum = SUM(t#)\nlast = t#R4C5\n";
			// last の指す4行目は、まだないことがある
			Book book = new TextReader().keepFormulaErrors(true).read("t# =\n | 1 | 2 |" + formulas + "\n" + tail);
			for (int time = 0; time < 4; time++) {
				int oldRows = table(book, "t#").getRowSize();
				int rows = 1 + random.nextInt(8);
				StringBuilder input = new StringBuilder("t#R1C1:RxC2 =\n");
				StringBuilder definition = new StringBuilder("t# =\n");
				for (int row = 1; row <= Math.max(rows, oldRows); row++) {
					String values = row > rows ? " | | |"
							: " | " + (random.nextInt(4) == 0 ? "" : random.nextInt(100)) + " | " + random.nextInt(100) + " |";
					definition.append(values).append(formulas).append('\n');
					if (row <= rows) {
						input.append(values).append('\n');
					}
				}
				new TextReader().readValues(book, input.toString());
				Book expected = new TextReader().keepFormulaErrors(true).read(definition + tail);
				for (Cell cell : table(expected, "t#").getCells()) {
					Cell actual = book.getCell(cell.getFullyQualifiedName());
					assertEquals("seed " + seed + " " + cell.getName(), cell.getValue(), actual.getValue());
					assertEquals(cell.getFormula(), actual.getFormula());
				}
				assertEquals(expected.getCell("Sheet1!sum").getValue(), book.getCell("Sheet1!sum").getValue());
				assertEquals(expected.getCell("Sheet1!last").getValue(), book.getCell("Sheet1!last").getValue());
			}
		}
	}

}
