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
/**
 *
 */
package test;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

import com.nissy_ki_chi.picosheet.Argument;
import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.FunctionRegistry;
import com.nissy_ki_chi.picosheet.FunctionSpec;
import com.nissy_ki_chi.picosheet.ParameterKind;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;
import com.nissy_ki_chi.picosheet.io.TextReadException;
import com.nissy_ki_chi.picosheet.io.TextReader;

import junit.framework.TestCase;

/**
 * TextReader(テキスト形式の読み込み)のテスト(DESIGN.md 5)。
 */
public class TextReaderTest extends TestCase {

	private static Book read(String text) throws TextReadException {
		return new TextReader().read(text);
	}

	private static String value(Book book, String name) {
		return book.getCell(name).getValueString();
	}

	/**
	 * 誤りの「行:桁 説明」が、書かれている順に expected と同じになること
	 */
	private static void assertProblems(TextReader reader, String text, String... expected) {
		try {
			reader.read(text);
		} catch (TextReadException e) {
			assertEquals(String.join("\n", expected), e.getProblems().stream()
					.map(p -> p.line() + ":" + p.column() + " " + p.message()).collect(Collectors.joining("\n")));
			return;
		}
		fail("TextReadException が発生しなかった: " + text);
	}

	private static void assertProblems(String text, String... expected) {
		assertProblems(new TextReader(), text, expected);
	}

	private static FunctionRegistry withTax() {
		return FunctionRegistry.withBuiltins().register("TAX", FunctionSpec.of(ParameterKind.VALUE),
				(args, context) -> new Value.Numeric(((Argument.Single) args.get(0)).value().asNumber()
						.multiply(new BigDecimal("1.1"), context.mathContext())));
	}

	/**
	 * 設計メモの例(DESIGN.md 5.2)を読めること
	 */
	public void testDesignExample() throws TextReadException {
		Book book = new TextReader(withTax()).read("""
				# 見積もりの計算
				book estimate [uses = "TAX"]

				sheet main [precision = 10, rounding = HALF_UP]

				price    = 1200                    [label = "単価"]
				qty      = 3                       [label = "数量"]
				memo     = "1行目の ""注意"" です"
				due      = DATE "2026-12-13"
				discount =                         # 空のセル
				subtotal = price * qty - discount
				total    = TAX(subtotal)
				         + rates#R2C1 * 0          # 行頭が演算子なので、前の行の続き

				items@   = price, total            [label = "表示する項目"]

				rates#   =
				  | 0.08 | "食品"   |
				  | 0.10 | "その他" |
				  [label = "税率"]

				sheet sub
				x = main!total * 2
				""");
		assertEquals("estimate", book.getName());
		Sheet main = book.getSheet("main");
		assertEquals(new MathContext(10, RoundingMode.HALF_UP), main.getMathContext());
		assertEquals("単価", main.getCell("price").getLabel());
		assertEquals("1行目の \"注意\" です", value(book, "main!memo"));
		assertEquals(LocalDateTime.of(2026, 12, 13, 0, 0), main.getCell("due").getValue().asDateTime());
		assertEquals(CellType.EMPTY, main.getCell("discount").getCellType());
		assertEquals(0, new BigDecimal("3960").compareTo(main.getCell("total").getValue().asNumber()));
		assertEquals(0, new BigDecimal("7920").compareTo(book.getCell("sub!x").getValue().asNumber()));
		assertEquals(2, main.getGroup("items@").getCells().size());
		assertEquals("表示する項目", main.getGroup("items@").getLabel());
		assertEquals(2, main.getTable("rates#").getRowSize());
		assertEquals(2, main.getTable("rates#").getColSize());
		assertEquals("その他", value(book, "main!rates#R2C2"));
		assertEquals("税率", main.getTable("rates#").getLabel());
		assertEquals(List.of(), book.getErrorCells());
	}

	/**
	 * 見出しがなければ Sheet1 に入ること。何もなければ空のブックになること
	 */
	public void testDefaultSheet() throws TextReadException {
		Book book = read("a = 1\nsheet s2\na = 2");
		assertEquals("1", value(book, "Sheet1!a"));
		assertEquals("2", value(book, "s2!a"));
		assertEquals(0, read("# 何もない\n\n").getSheets().size());
	}

	/**
	 * 字下げしても意味が変わらず、BOM と CRLF も読めること。Reader からも読めること
	 */
	public void testLayout() throws IOException, TextReadException {
		Book book = new TextReader().read(new StringReader(
				"\uFEFFsheet s\r\n\tdiscount =\r\n    price = 100\r\n  total=price-discount\r\n"));
		assertEquals("", value(book, "s!discount"));
		assertEquals("100", value(book, "s!total"));
	}

	/**
	 * 行の接続(DESIGN.md 5.3)
	 */
	public void testContinuation() throws TextReadException {
		Book book = read("""
				a = 10
				# 間のコメントと空行は、接続を切らない

				  + 5   # ここにもコメント
				- 3
				b = IF(a >= 10,   # 括弧の中 ( は数えない
				1,
				"(")
				g@ = a
				   , b
				   [
				   label = "[(#"
				   ]
				c = SUM(g@)
				""");
		assertEquals("12", value(book, "Sheet1!a"));
		assertEquals("1", value(book, "Sheet1!b"));
		assertEquals("13", value(book, "Sheet1!c"));
		assertEquals("[(#", book.getSheet("Sheet1").getGroup("g@").getLabel());
		// 行末の演算子では続かない
		assertProblems("a = 1 +\nb = 2", "1:7 Formula ends unexpectedly");
	}

	/**
	 * コメントと、テーブルの名前の # を区別すること
	 */
	public void testComment() throws TextReadException {
		Book book = read("t#=|1|\na = SUM(t#) # コメント\ns = \"a # b\" # c");
		assertEquals("1", value(book, "Sheet1!a"));
		assertEquals("a # b", value(book, "Sheet1!s"));
	}

	/**
	 * リテラル1つと - の付いた数値は値、それ以外は式になること(DESIGN.md 5.5)
	 */
	public void testValueOrFormula() throws TextReadException {
		Book book = read("""
				n = 1.50
				m = -5
				t = "123"
				e = ""
				b = true
				d = DATETIME "2026-12-13T09:00"
				f1 = (5)
				f2 = -(5)
				f3 = --5
				f4 = 5%
				f5 = n
				""");
		Sheet sheet = book.getSheet("Sheet1");
		assertEquals(CellType.NUMBER, sheet.getCell("n").getCellType());
		assertEquals(CellType.NUMBER, sheet.getCell("m").getCellType());
		assertEquals("-5", value(book, "Sheet1!m"));
		assertEquals(CellType.STRING, sheet.getCell("t").getCellType());
		assertEquals(CellType.STRING, sheet.getCell("e").getCellType());
		assertEquals(CellType.BOOLEAN, sheet.getCell("b").getCellType());
		assertEquals(CellType.DATE, sheet.getCell("d").getCellType());
		for (String name : List.of("f1", "f2", "f3", "f4", "f5")) {
			assertEquals(name, CellType.FORMULA, sheet.getCell(name).getCellType());
		}
		assertEquals("=(5)", sheet.getCell("f1").getFormula());
	}

	/**
	 * 書く順番は自由であること。ほかのシートも、あとから書いたグループとテーブルも参照できること
	 */
	public void testAnyOrder() throws TextReadException {
		Book book = read("""
				sheet s1
				total = SUM(g@) + SUM(s2!t#) + s2!x
				t#R1C1 = 7
				g@ = a, t#R1C1
				a = 1
				t# = | 100 |
				sheet s2
				t# = | 10 | 20 |
				x = 1000
				""");
		// 7 は、テーブルの行に書いた 100 と置き換わる
		assertEquals("1038", value(book, "s1!total"));
		// 読み込んだあとの変更も伝わること
		book.getCell("s1!a").setNumberValue(2);
		book.getCell("s2!t#R1C2").setNumberValue(21);
		assertEquals("1040", value(book, "s1!total"));
	}

	/**
	 * テーブルの中の式。空のセル、シート名のない参照、R1C1 だけの参照
	 */
	public void testTableFormulas() throws TextReadException {
		Book book = read("""
				sheet s1
				rate = 1
				sheet s2
				rate = 2
				t# =
				  | 10 | R1C1 * rate | "a|b" |
				  | -1 |             | IF(rate > 1, SUM(t#R1C1:R1C2), 0) |
				""");
		assertEquals("20", value(book, "s2!t#R1C2"));
		assertEquals("a|b", value(book, "s2!t#R1C3"));
		assertEquals("-1", value(book, "s2!t#R2C1"));
		assertEquals(CellType.EMPTY, book.getCell("s2!t#R2C2").getCellType());
		assertEquals("30", value(book, "s2!t#R2C3"));
		book.getCell("s2!t#R1C1").setNumberValue(100);
		assertEquals("300", value(book, "s2!t#R2C3"));
	}

	/**
	 * book と sheet をセルの名前にも使えること。シートの桁数で値を丸めること
	 */
	public void testHeadingWordsAndPrecision() throws TextReadException {
		Book book = read("book = 1\nsheet = book + 1\nsheet s [precision = 3]\nx = 1.2345\ny = 1/3");
		assertEquals("Book1", book.getName());
		assertEquals("2", value(book, "Sheet1!sheet"));
		assertEquals("1.23", value(book, "s!x"));
		assertEquals("0.333", value(book, "s!y"));
	}

	/**
	 * ハッシュ値が同じになる名前(Aa と BB)の空のセルも、区別すること
	 */
	public void testNamesWithSameHash() throws TextReadException {
		assertEquals("Aa".hashCode(), "BB".hashCode());
		Book book = read("Aa =\nBB = 5");
		assertEquals("", value(book, "Sheet1!Aa"));
		assertEquals("5", value(book, "Sheet1!BB"));
	}

	/**
	 * 形式の誤りを、行と桁を付けてすべて知らせること
	 */
	public void testAllProblemsAreCollected() {
		assertProblems("""
				price 1200
				ok = 1
				  x = 1 2
				y = "abc
				z = SUM(1,
				    2
				""",
				"1:7 Expected '=' after 'price'",
				"3:9 Unexpected '2'",
				"4:5 Unclosed string",
				"5:8 Unclosed '('");
	}

	/**
	 * 続きの行にある誤りも、その行と桁で知らせること
	 */
	public void testProblemOnContinuationLine() {
		assertProblems("a = 1\n  + 2\n    * * 3", "3:7 Unexpected '*'");
		assertProblems("a = 1\n  + nothing", "2:5 Reference not found: nothing");
	}

	public void testStatementProblems() {
		assertProblems("+ 1", "1:1 Expected a name but found '+'");
		assertProblems("a == 5", "1:4 Unexpected '='");
		assertProblems("s2!x = 1", "1:1 Cannot define a cell of another sheet here; write it under 'sheet s2'");
		assertProblems("a = 1\nbook b", "2:1 'book' must be the first statement");
		assertProblems("sheet", "1:6 Expected a sheet name after 'sheet'");
		assertProblems("sheet a b", "1:9 Unexpected 'b'");
		assertProblems("sheet a\nsheet b\nsheet a", "3:7 Sheet 'a' is already defined");
		assertProblems("a = 1\nsheet Sheet1", "2:7 Sheet 'Sheet1' is already defined");
		assertProblems("a = 1\na = 2", "2:1 'a' is already defined");
		assertProblems("true = 1", "1:1 'true' cannot be used as a cell name");
		assertProblems("\u3000a = 1", "1:1 Expected a name but found '\u3000'");
	}

	public void testAttributeProblems() {
		assertProblems("a = 1 [lable = \"x\"]", "1:8 Unknown attribute 'lable' for a cell");
		assertProblems("a = 1 [label = \"x\", label = \"y\"]", "1:21 Attribute 'label' is already specified");
		assertProblems("a = 1 [label = x]", "1:16 'label' must be a string");
		assertProblems("a = 1 []", "1:8 Expected an attribute name");
		assertProblems("a = 1 [label = \"x\"] 2", "1:21 Unexpected '2'");
		assertProblems("sheet s [precision = -1]", "1:22 'precision' must be an integer of 0 or more");
		assertProblems("sheet s [rounding = UNNECESSARY]", "1:21 Unknown rounding mode: UNNECESSARY");
		assertProblems("t# = | 1 |\nt#R1C1 = 2 [label = \"x\"]", "2:13 Unknown attribute 'label' for a table cell");
		assertProblems("book b [uses = \"SUM, TAX\"]", "1:16 Function 'TAX' is not registered");
	}

	public void testTableAndGroupProblems() {
		assertProblems("t# =", "1:1 A table needs at least one row");
		assertProblems("t# =\n | 1 | 2 |\n | 3 |", "3:2 Expected 2 columns but found 1");
		assertProblems("t# =\n | 1 | 2", "2:8 A table row must end with '|'");
		assertProblems("t# = 1", "1:6 A table row must start with '|'");
		assertProblems("t# = | 1 |\nt#R2C1 = 1", "2:1 Table cell not found: t#R2C1");
		assertProblems("t# = | 1 |\nt#R0C1 = 1", "2:1 Row and column numbers start at 1, without leading zeros");
		assertProblems("a = 1\ng@ = a, b", "2:9 Cell not found: b");
		assertProblems("a = 1\ng@ = a,", "2:8 Expected a cell name");
		assertProblems("g@ = s2!x\nsheet s2\nx = 1", "1:6 A group can only contain cells of its own sheet: 's2!x'");
	}

	/**
	 * ない名前と、登録されていない関数は、計算で読まない部分にあっても誤りになること
	 */
	public void testNameProblems() {
		assertProblems("""
				a = IF(TRUE, 1, nothing)
				b = foo(1) + s9!x + SUM(g@, t#, u#R1C1:R9C9)
				u# = | R1C1 | R2C2 |
				""",
				"1:17 Reference not found: nothing",
				"2:5 Function 'foo' is not registered",
				"2:14 Reference not found: s9!x",
				"2:25 Reference not found: g@",
				"2:29 Reference not found: t#",
				"2:33 Reference not found: u#R1C1:R9C9",
				"3:15 Reference not found: R2C2");
	}

	/**
	 * 指定すれば、式の誤りをエラー値として残すこと。形式の誤りは例外のまま
	 */
	public void testKeepFormulaErrors() throws TextReadException {
		TextReader reader = new TextReader().keepFormulaErrors(true);
		Book book = reader.read("a = 1 2\nb = nothing\nc = foo()\nd = = 5\ne = a + 1\nf = 3");
		assertEquals(ErrorKind.INVALID_FORMULA, ((Value.Error) book.getCell("Sheet1!a").getValue()).kind());
		assertEquals(ErrorKind.INVALID_REFERENCE, ((Value.Error) book.getCell("Sheet1!b").getValue()).kind());
		assertEquals(ErrorKind.UNRECOGNIZED_NAME, ((Value.Error) book.getCell("Sheet1!c").getValue()).kind());
		assertEquals(ErrorKind.INVALID_FORMULA, ((Value.Error) book.getCell("Sheet1!d").getValue()).kind());
		assertEquals("Sheet1!a", ((Value.Error) book.getCell("Sheet1!e").getValue()).origin());
		assertEquals("3", value(book, "Sheet1!f"));
		assertProblems(reader, "a 1", "1:3 Expected '=' after 'a'");
	}

	/**
	 * 計算して分かるエラー(0除算など)は、読み込みの誤りにしないこと
	 */
	public void testCalculationErrorIsNotAProblem() throws TextReadException {
		Book book = read("a = 1/0\nb = c\nc = b");
		assertEquals(ErrorKind.DIVIDE_BY_ZERO, ((Value.Error) book.getCell("Sheet1!a").getValue()).kind());
		assertEquals(ErrorKind.CIRCULAR_REFERENCE, ((Value.Error) book.getCell("Sheet1!b").getValue()).kind());
	}

	/**
	 * 関数の一覧は写しなので、読み込んだあとに変えてもブックに影響しないこと
	 */
	public void testFunctionsAreCopied() throws TextReadException {
		FunctionRegistry functions = withTax();
		Book book = new TextReader(functions).read("a = 100\nb = TAX(a)");
		functions.remove("TAX");
		book.getCell("Sheet1!a").setNumberValue(200);
		assertEquals(0, new BigDecimal("220").compareTo(book.getCell("Sheet1!b").getValue().asNumber()));
	}

}
