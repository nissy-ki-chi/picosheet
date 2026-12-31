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

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;
import com.nissy_ki_chi.picosheet.io.TextReadException;
import com.nissy_ki_chi.picosheet.io.TextReader;
import com.nissy_ki_chi.picosheet.io.TextWriteException;
import com.nissy_ki_chi.picosheet.io.TextWriter;
import com.nissy_ki_chi.picosheet.io.XMLReader;
import com.nissy_ki_chi.picosheet.io.XMLWriter;

import junit.framework.TestCase;

/**
 * テーブルの中の相対参照(RC3、R[-1]C3)のテスト(#52、DESIGN.md 3.25)。
 */
public class RelativeReferenceTest extends TestCase {

	private static Book read(String text) throws TextReadException {
		return new TextReader().read(text);
	}

	private static String value(Book book, String name) {
		return book.getCell("Sheet1!" + name).getValueString();
	}

	private static String formula(Table table, int row, int column) {
		return table.getCell(row, column).getFormula();
	}

	private static ErrorKind error(Cell cell) {
		return cell.getValue() instanceof Value.Error error ? error.kind() : null;
	}

	private static void assertProblems(String text, String... expected) {
		try {
			read(text);
		} catch (TextReadException e) {
			assertEquals(String.join("\n", expected), e.getProblems().stream()
					.map(p -> p.line() + ":" + p.column() + " " + p.message()).collect(Collectors.joining("\n")));
			return;
		}
		fail("TextReadException が発生しなかった: " + text);
	}

	private static final String LEDGER = """
			t# =
			  | 100 | 2 | RC1 * RC2     | RC3                |
			  | 200 | 3 | t#RC1 * RC2   | R[-1]C4 + RC3      |
			  | 300 | 4 | Sheet1!t#RC1 * t#R[0]C2 | SUM(R1C3:RC3) |
			  | 400 | 5 | SUM(t#RC1:RC1) * RC2 | SUM(t#R1C3:R[-1]C3) + RC3 |
			""";

	/**
	 * 同じ行と、上の行と、累計の範囲を指せること。テーブルの名前は省いてもよいこと
	 */
	public void testCalculation() throws TextReadException {
		Book book = read(LEDGER + "next = SUM(t#RxC4)\n");
		assertEquals("200", value(book, "t#R1C3"));
		assertEquals("600", value(book, "t#R2C3"));
		assertEquals("1200", value(book, "t#R3C3"));
		assertEquals("2000", value(book, "t#R4C3"));
		assertEquals("200", value(book, "t#R1C4"));
		assertEquals("800", value(book, "t#R2C4"));
		assertEquals("2000", value(book, "t#R3C4"));
		assertEquals("4000", value(book, "t#R4C4"));
		assertEquals("7000", value(book, "next"));
		// 参照先が変われば、再計算される
		book.getCell("Sheet1!t#R1C1").setNumberValue(1000);
		assertEquals("5800", value(book, "t#R4C4"));
	}

	/**
	 * 1行全体と、下の行と、ほかのテーブルの同じ行も指せること
	 */
	public void testOtherForms() throws TextReadException {
		Book book = read("""
				u# =
				  | 1 | 2 |
				  | 3 | 4 |
				t# =
				  | SUM(u#RCx) | R[1]C1 | R[+1]C1 | SUM(R1C1:RxC1) |
				  | SUM(u#R[-1]Cx) | u#RC2 | 0 | SUM(R1C1:R2C1) |
				""");
		assertEquals("3", value(book, "t#R1C1"));
		assertEquals("3", value(book, "t#R1C2"));
		assertEquals("3", value(book, "t#R1C3"));
		assertEquals("6", value(book, "t#R1C4"));
		assertEquals("4", value(book, "t#R2C2"));
		assertEquals("6", value(book, "t#R2C4"));
	}

	/**
	 * テーブルの外を指したら、参照のエラーになること。行ができれば直ること
	 */
	public void testOutsideTheTable() {
		Table table = new Book("b").addSheet("s").addTable("t#", 2, 2);
		for (String formula : List.of("R[-1]C1", "R[1]C1", "t#R[-1]C1", "SUM(R1C1:R[-1]C1)", "SUM(R[-5]C1:RC1)",
				"R[99999999999]C1", "R[-99999999999]C1", "R[-2147483648]C1")) {
			Cell cell = table.getCell(formula.contains("R[1]") ? 2 : 1, 2).setFormula(formula);
			assertEquals(formula, ErrorKind.INVALID_REFERENCE, error(cell));
		}
		table.addRow();
		assertNull(error(table.getCell(2, 2)));
		table.getCell(3, 1).setNumberValue(7);
		assertEquals("7", table.getCell(2, 2).getValueString());
	}

	/**
	 * テーブルの外のセルでは、相対参照は誤りになること。名前だけの RC3 は、セルの名前のままであること
	 */
	public void testOutsideCells() throws Exception {
		Sheet sheet = new Book("b").addSheet("s");
		sheet.addTable("t#", 2, 2);
		for (String formula : List.of("t#RC1", "R[-1]C1", "1 + SUM(t#R1C1:RC1)", "SUM(R1C1:R2C1)", "SUM(s!t#RCx)")) {
			Cell cell = sheet.addCell("a").setFormula(formula);
			assertEquals(formula, ErrorKind.INVALID_FORMULA, error(cell));
			sheet.deleteCell("a");
		}
		sheet.addCell("RC3").setNumberValue(5);
		assertEquals("10", sheet.addCell("b").setFormula("RC3 * 2").getValueString());

		assertProblems("t# =\n | 1 |\na = 1 + t#RC1\nb = R[-1]C1 [label = \"x\"]\n",
				"3:9 't#RC1' can only be used in a table cell", "4:5 'R[-1]C1' can only be used in a table cell");
		assertProblems("t# =\n | R[-1]C1 | 1 + RC5 | SUM(R1C2:R9C2) |\n",
				"2:4 Reference not found: R[-1]C1", "2:18 Reference not found: RC5", "2:28 Reference not found: R1C2:R9C2");

		sheet.addCell("c").setFormula("t#RC1");
		try {
			new TextWriter().write(sheet.getBook());
			fail();
		} catch (TextWriteException e) {
			// 読み直せない式は書き出さない
		}
	}

	/**
	 * 相対参照の [ を、属性の始まりと取り違えないこと
	 */
	public void testAttributesAfterRelativeReference() throws TextReadException {
		Book book = read("t# =\n | 5 |\n | 0 |\nt#R2C1 = R[-1]C1 * 2\na = 1 [label = \"R[-1]C1\"]\n");
		assertEquals("10", value(book, "t#R2C1"));
		assertEquals("R[-1]C1", book.getCell("Sheet1!a").getLabel());
		assertProblems("a = 5 [1]\n", "1:8 Expected an attribute name");
	}

	/**
	 * 行を挿入・削除しても、同じセルを指し続けること。間に行が入れば差を直し、ほかの部分は書かれたまま残すこと
	 */
	public void testInsertAndDeleteRows() throws TextReadException {
		Book book = read(LEDGER);
		Table table = book.getSheet("Sheet1").getTable("t#");
		table.insertRow(2);
		assertEquals("=RC1 * RC2", formula(table, 1, 3));
		assertEquals("=t#RC1 * RC2", formula(table, 3, 3));
		assertEquals("=R[-2]C4 + RC3", formula(table, 3, 4));
		assertEquals("=Sheet1!t#RC1 * t#R[0]C2", formula(table, 4, 3));
		assertEquals("=SUM(R1C3:RC3)", formula(table, 4, 4));
		assertEquals("=SUM(t#R1C3:R[-1]C3) + RC3", formula(table, 5, 4));
		assertEquals("4000", value(book, "t#R5C4"));
		table.deleteRow(2);
		assertEquals("=R[-1]C4 + RC3", formula(table, 2, 4));
		// 指していた行を消すと、参照のエラーになる
		table.deleteRow(1);
		assertEquals("=#REF! + RC3", formula(table, 1, 4));
		assertEquals(ErrorKind.INVALID_REFERENCE, error(table.getCell(1, 4)));
		assertEquals("=SUM(R1C3:RC3)", formula(table, 2, 4));
		// 動いたあとも、再計算される
		table.getCell(2, 1).setNumberValue(1000);
		assertEquals("4600", value(book, "t#R2C4"));
	}

	/**
	 * 列を挿入しても、同じセルを指し続けること
	 */
	public void testInsertColumn() throws TextReadException {
		Book book = read(LEDGER);
		Table table = book.getSheet("Sheet1").getTable("t#");
		table.insertColumn(2);
		assertEquals("=R[-1]C5 + RC4", formula(table, 2, 5));
		assertEquals("=SUM(t#R1C4:R[-1]C4) + RC4", formula(table, 4, 5));
		assertEquals("4000", value(book, "t#R4C5"));
	}

	/**
	 * 式のあるセルか、参照先のテーブルのどちらが動いても、ほかのテーブルの同じセルを指し続けること
	 */
	public void testReferenceToAnotherTable() throws TextReadException {
		Book book = read("""
				u# =
				  | 1 |
				  | 2 |
				  | 3 |
				t# =
				  | u#RC1 |
				  | u#RC1 |
				  | SUM(u#R1C1:RC1) |
				""");
		Table t = book.getSheet("Sheet1").getTable("t#");
		t.insertRow(2);
		assertEquals("=u#RC1", formula(t, 1, 1));
		assertEquals("=u#R[-1]C1", formula(t, 3, 1));
		assertEquals("=SUM(u#R1C1:R[-1]C1)", formula(t, 4, 1));
		assertEquals("2", value(book, "t#R3C1"));
		book.getSheet("Sheet1").getTable("u#").insertRow(2);
		assertEquals("=u#RC1", formula(t, 3, 1));
		assertEquals("=SUM(u#R1C1:RC1)", formula(t, 4, 1));
		assertEquals("6", value(book, "t#R4C1"));
		// 登録し直した参照で、再計算される
		book.getCell("Sheet1!u#R3C1").setNumberValue(20);
		assertEquals("20", value(book, "t#R3C1"));
		assertEquals("24", value(book, "t#R4C1"));
	}

	/**
	 * テキストと XML に書き出して読み直しても、式と値が変わらないこと
	 */
	public void testWriteAndRead() throws Exception {
		Book book = read(LEDGER);
		Book text = read(new TextWriter().write(book));
		Book xml = new XMLReader().read(new XMLWriter().write(book));
		for (Cell cell : book.getSheet("Sheet1").getTable("t#").getCells()) {
			for (Book again : List.of(text, xml)) {
				Cell other = again.getCell(cell.getFullyQualifiedName());
				assertEquals(cell.getFormula(), other.getFormula());
				assertEquals(cell.getValueString(), other.getValueString());
			}
		}
	}

	/**
	 * シートの名前を変えても、相対参照のまま正しく計算すること
	 */
	public void testRenameSheet() throws TextReadException {
		Book book = read(LEDGER);
		book.renameSheet("Sheet1", "main");
		assertEquals("=main!t#RC1 * t#R[0]C2", book.getCell("main!t#R3C3").getFormula());
		book.getCell("main!t#R1C1").setNumberValue(1000);
		assertEquals("5800", book.getCell("main!t#R4C4").getValueString());
	}

	/**
	 * 相対参照で書いた表と行番号で書いた表が、挿入・削除・値の変更を続けても、いつも同じ結果になること
	 */
	public void testSameAsAbsoluteReferences() {
		for (int seed = 0; seed < 300; seed++) {
			Random random = new Random(seed);
			Sheet relative = new Book("b").addSheet("s");
			Sheet absolute = new Book("b").addSheet("s");
			List<Sheet> sheets = List.of(relative, absolute);
			for (Sheet sheet : sheets) {
				for (String name : List.of("t#", "u#")) {
					Table table = sheet.addTable(name, 6, 3);
					for (int row = 1; row <= 6; row++) {
						table.getCell(row, 1).setNumberValue(row * (name.equals("t#") ? 10 : 1000));
					}
				}
			}
			for (int row = 1; row <= 6; row++) {
				for (int column = 2; column <= 3; column++) {
					String target = random.nextBoolean() ? "t#" : "u#";
					int from = random.nextInt(8);
					int to = random.nextInt(8);
					boolean range = random.nextBoolean();
					String prefix = target.equals("t#") && random.nextBoolean() ? "" : target;
					String offsetFrom = from == row ? "R" : "R[" + (from - row) + "]";
					String offsetTo = to == row ? "R" : "R[" + (to - row) + "]";
					relative.getTable("t#").getCell(row, column).setFormula(
							range ? "SUM(" + prefix + offsetFrom + "C1:" + offsetTo + "C1)" : prefix + offsetFrom + "C1");
					absolute.getTable("t#").getCell(row, column).setFormula(
							range ? "SUM(" + target + "R" + from + "C1:R" + to + "C1)" : target + "R" + from + "C1");
				}
			}
			List<String> steps = new ArrayList<>();
			for (int step = 0; step < 12; step++) {
				String name = random.nextBoolean() ? "t#" : "u#";
				int size = relative.getTable(name).getRowSize();
				int position = 1 + random.nextInt(size);
				int count = 1 + random.nextInt(2);
				int action = random.nextInt(3);
				steps.add(name + " " + action + " " + position + " " + count);
				for (Sheet sheet : sheets) {
					Table table = sheet.getTable(name);
					if (action == 0) {
						table.insertRow(position, count);
					} else if (action == 1 && position + count - 1 <= size && count < size) {
						table.deleteRow(position, count);
					} else {
						table.getCell(position, 1).setNumberValue(step * 7 + 1);
					}
				}
				Table expected = absolute.getTable("t#");
				Table actual = relative.getTable("t#");
				for (int row = 1; row <= expected.getRowSize(); row++) {
					for (int column = 1; column <= 3; column++) {
						Cell e = expected.getCell(row, column);
						Cell a = actual.getCell(row, column);
						String message = "seed " + seed + " " + steps + " R" + row + "C" + column + " " + e.getFormula() + " / " + a.getFormula();
						assertEquals(message, error(e), error(a));
						if (error(e) == null) {
							assertEquals(message, e.getValue(), a.getValue());
						}
					}
				}
			}
		}
	}

}
