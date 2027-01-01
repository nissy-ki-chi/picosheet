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
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.FunctionRegistry;
import com.nissy_ki_chi.picosheet.FunctionSpec;
import com.nissy_ki_chi.picosheet.ParameterKind;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;
import com.nissy_ki_chi.picosheet.io.TextReadException;
import com.nissy_ki_chi.picosheet.io.TextReader;
import com.nissy_ki_chi.picosheet.io.TextWriter;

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
	 * 20行を超えるテーブルを読んで書き出しても、行が増えたり減ったりしないこと(#7)
	 */
	public void testLargeTable() throws Exception {
		StringBuilder text = new StringBuilder("sheet main\nt# =\n");
		for (int row = 1; row <= 50; row++) {
			text.append("  | ").append(row).append(" |\n");
		}
		text.append("total = SUM(t#)\n");
		Book book = read(text.toString());
		assertEquals(50, book.getSheet("main").getTable("t#").getRowSize());
		assertEquals("1275", value(book, "main!total"));
		Book again = read(new TextWriter().write(book));
		assertEquals(50, again.getSheet("main").getTable("t#").getRowSize());
		assertEquals("1275", value(again, "main!total"));
	}

	/**
	 * テーブルを使う検索と条件付きの集計、日付の関数を書けること
	 */
	public void testLookupAndDateFunctions() throws TextReadException {
		Book book = read("""
				sheet main
				  rates# =
				    | 0      | 500 |
				    | 10000  | 300 |
				    | 30000  | 0   |
				  amount = 12000
				  fee    = VLOOKUP(amount, rates#, 2)
				  high   = SUMIF(rates#RxC1, ">=10000", rates#RxC2)
				  due    = EOMONTH(DATE(2026, 1, 31), 1)
				""");
		assertEquals("300", value(book, "main!fee"));
		assertEquals("300", value(book, "main!high"));
		assertEquals("2026-02-28T00:00:00.000", value(book, "main!due"));
	}

	/**
	 * 値として書く数値には、数字の間のどこにでもカンマを入れられること(#51)
	 */
	public void testCommasInNumbers() throws TextReadException {
		Book book = read("""
				western  = 38,000,000        [label = "3桁"]
				indian   = 3,80,00,000       # インド式
				japanese = 3800,0000
				negative = -1,200
				decimal  = 1,234.5
				fraction = 0.123,456
				european = 1,5
				t# =
				  | 1,950,000 | 0.10 | -97,500 |
				t#R1C2 = 1,2,3
				sum = SUM(t#)
				""");
		assertEquals(new BigDecimal("38000000"), book.getCell("Sheet1!western").getValue().asNumber());
		assertEquals(new BigDecimal("38000000"), book.getCell("Sheet1!indian").getValue().asNumber());
		assertEquals(new BigDecimal("38000000"), book.getCell("Sheet1!japanese").getValue().asNumber());
		assertEquals(new BigDecimal("-1200"), book.getCell("Sheet1!negative").getValue().asNumber());
		assertEquals(new BigDecimal("1234.5"), book.getCell("Sheet1!decimal").getValue().asNumber());
		assertEquals(new BigDecimal("0.123456"), book.getCell("Sheet1!fraction").getValue().asNumber());
		assertEquals("15", value(book, "Sheet1!european"));
		assertEquals(CellType.NUMBER, book.getCell("Sheet1!western").getCellType());
		assertEquals("3桁", book.getCell("Sheet1!western").getLabel());
		assertEquals("1852623", value(book, "Sheet1!sum"));
	}

	/**
	 * 数字の間にないカンマは誤りにし、その位置を知らせること(#51)
	 */
	public void testMisplacedCommas() {
		String message = "A comma in a number must be between two digits";
		assertProblems("""
				a = 1,000,,000
				b = ,100
				c = 100,
				d = 1,.5
				e = 1.,5
				t# =
				  | 1 | -2,,000 |
				""", "1:10 " + message, "2:5 " + message, "3:8 " + message, "4:6 " + message, "5:7 " + message,
				"7:11 " + message);
		assertProblems("a = 1.5,2.5\n", "1:8 Unexpected ','");
	}

	/**
	 * 式の中のカンマは引数の区切りのままで、文字列の中のカンマは残ること(#51)
	 */
	public void testCommasOutsidePlainNumbers() throws TextReadException {
		Book book = read("""
				max  = MAX(1,200)
				list = SUM(1,2,3)
				text = "1,000"
				""");
		assertEquals("200", value(book, "Sheet1!max"));
		assertEquals("6", value(book, "Sheet1!list"));
		assertEquals(new Value.Text("1,000"), book.getCell("Sheet1!text").getValue());
		assertProblems("a = 1,200 * 2\nb = (1,200)\nc = 1, 200\n",
				"1:6 Unexpected ','", "2:7 Unexpected ','", "3:6 Unexpected ','");
	}

	/**
	 * 入力値だけのテキストでもカンマを使え、書き出すとカンマは付かないこと(#51)
	 */
	public void testCommasInInputValues() throws Exception {
		Book book = read("a = 0\nt# =\n | 0 | a * 2 |\n");
		new TextReader().readValues(book, "a = 48,75,000.00\nt#R1C1 = 2,50,000\n");
		assertEquals(new BigDecimal("4875000.00"), book.getCell("Sheet1!a").getValue().asNumber());
		assertEquals("250000", value(book, "Sheet1!t#R1C1"));
		assertFalse(new TextWriter().write(book).contains(","));
	}

	/**
	 * 式の誤りをエラー値として残す設定では、カンマの誤りもエラー値になること(#51)
	 */
	public void testMisplacedCommasKeptAsErrors() throws TextReadException {
		Book book = new TextReader().keepFormulaErrors(true).read("a = 1,,000\nb = 1,000\n");
		assertEquals(ErrorKind.INVALID_FORMULA, ((Value.Error) book.getCell("Sheet1!a").getValue()).kind());
		assertEquals("1000", value(book, "Sheet1!b"));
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
	 * リテラル1つと、- や % の付いた数値は値、それ以外は式になること(DESIGN.md 5.5)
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
				f4 = 5%%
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
	 * 後ろに % が1つ付いた数値は値になり、カンマも入れられること。定義でもテーブルでも入力でも同じこと(DESIGN.md 5.5)
	 */
	public void testPercentValue() throws TextReadException {
		Book book = read("a = 8%\nb = -2.5 %\nc = 1,200%\nd = 0%\nt# = | 10% |\nsum = a + t#R1C1");
		Sheet sheet = book.getSheet("Sheet1");
		for (String name : List.of("a", "b", "c", "d", "t#R1C1")) {
			assertEquals(name, CellType.NUMBER, sheet.getCell(name).getCellType());
		}
		assertEquals("0.08", value(book, "Sheet1!a"));
		assertEquals("-0.025", value(book, "Sheet1!b"));
		assertEquals("12.00", value(book, "Sheet1!c"));
		assertEquals("0.18", value(book, "Sheet1!sum"));
		new TextReader().readValues(book, "a = 5%\nd = 3%\nt#R1C1 = 20%");
		assertEquals("0.25", value(book, "Sheet1!sum"));
		assertEquals("0.03", value(book, "Sheet1!d"));
	}

	/**
	 * % を使った計算と、括弧や % の重なりがあるものは、式のままであること
	 */
	public void testPercentFormula() throws TextReadException {
		Book book = read("a = (8%)\nb = 8%%\nc = 8%+1\nd = +8%\ne = a%\nf = -(8)%");
		for (Cell cell : book.getSheet("Sheet1").getCells()) {
			assertEquals(cell.getName(), CellType.FORMULA, cell.getCellType());
		}
		assertProblems(new TextReader(), "a = 1,,0%", "1:6 A comma in a number must be between two digits");
	}

	/**
	 * 式の入ったセルに値を入れようとしたときの説明では、長い式は途中で切り、改行は空白にすること
	 */
	public void testLongFormulaInProblem() throws TextReadException {
		Book book = read("a = (1 +\n  1)\nb = \"123456789012345678901234567890123456789𠮷\" & 1");
		try {
			new TextReader().readValues(book, "a = 1\nb = 1");
			fail();
		} catch (TextReadException e) {
			assertEquals("Sheet1!a: Cell has the formula '=(1 + 1)', so a value cannot be put in it", e.getProblems().get(0).message());
			assertEquals("Sheet1!b: Cell has the formula '=\"123456789012345678901234567890123456789...', so a value cannot be put in it",
					e.getProblems().get(1).message());
		}
	}

	/**
	 * 範囲の書き間違いには、正しい書き方を知らせること。表の計算とは区別すること
	 */
	public void testMisspelledRange() throws TextReadException {
		String t = "t# = | 1 | 2 |\n";
		String other = "' is not a valid range. Write t#R1C2 for a cell, t#RxC2 for a column or t#R1Cx for a row";
		assertProblems(new TextReader(), t + "a = SUM(t#C2)", "2:9 't#C2' is not a valid range. Write t#RxC2 for the whole column");
		assertProblems(new TextReader(), t + "a = t#c12", "2:5 't#c12' is not a valid range. Write t#RxC12 for the whole column");
		assertProblems(new TextReader(), t + "a = SUM(t#R1)", "2:9 't#R1' is not a valid range. Write t#R1Cx for the whole row");
		assertProblems(new TextReader(), t + "a = SUM(Sheet1!t#C2)",
				"2:9 'Sheet1!t#C2' is not a valid range. Write Sheet1!t#RxC2 for the whole column");
		assertProblems(new TextReader(), t + "a = SUM(t#r1c1)", "2:9 't#r1c1" + other);
		assertProblems(new TextReader(), t + "a = SUM(t#price)", "2:9 't#price" + other);
		for (String formula : List.of("SUM(t#*t#)", "SUM(t# C2)", "SUM(t#RxC1 C2)")) {
			String name = formula.contains("RxC1") ? "t#RxC1" : "t#";
			assertProblems(new TextReader(), t + "a = " + formula, "2:9 '" + name + "' can only be used by itself as a function argument");
		}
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

	// ---- 入力値だけの読み込み(DESIGN.md 5.10) ----

	private static Book quote() throws TextReadException {
		return read("""
				note = "old"
				sheet main [precision = 3]
				price = 1200
				qty = 3
				memo = "m"
				rates# =
				  | 0.08 | "食品" |
				  | 0.10 | price * 2 |
				total = price * qty + rates#R2C1
				items@ = price, qty
				sheet sub
				x = main!total * 2
				""");
	}

	/**
	 * readValues の誤りが expected と同じで、ブックが何も変わらないこと
	 */
	private static void assertValueProblems(TextReader reader, String text, String... expected) throws TextReadException {
		Book book = quote();
		try {
			reader.readValues(book, text);
		} catch (TextReadException e) {
			assertEquals(String.join("\n", expected), e.getProblems().stream()
					.map(p -> p.line() + ":" + p.column() + " " + p.message()).collect(Collectors.joining("\n")));
			assertEquals("old", value(book, "Sheet1!note"));
			assertEquals("1200", book.getCell("main!price").getValue().asNumber().toPlainString());
			assertEquals("3", value(book, "main!qty"));
			assertEquals("m", value(book, "main!memo"));
			assertEquals("0.10", value(book, "main!rates#R2C1"));
			return;
		}
		fail("TextReadException が発生しなかった: " + text);
	}

	/**
	 * 値だけを入れ替えて、別のシートのセルまで再計算すること。書かなかったセルは前の値のまま
	 */
	public void testReadValues() throws TextReadException {
		Book book = quote();
		new TextReader().readValues(book, """
				note = "a ""b"" [c] # d"   # コメント
				sheet main
				  price = -100
				  memo =
				  rates#R2C1 = 1
				""");
		assertEquals("a \"b\" [c] # d", value(book, "Sheet1!note"));
		assertEquals(new Value.Empty(), book.getCell("main!memo").getValue());
		assertEquals(0, new BigDecimal("-299").compareTo(book.getCell("main!total").getValue().asNumber()));
		assertEquals(0, new BigDecimal("-598").compareTo(book.getCell("sub!x").getValue().asNumber()));
	}

	/**
	 * 値の型は書き方で決まり、数値はシートの精度で丸めること
	 */
	public void testReadValuesTypes() throws TextReadException {
		Book book = quote();
		TextReader reader = new TextReader();
		reader.readValues(book, "sheet main\nprice = 1.2345\nqty = TRUE\nmemo = DATE \"2026-12-26\"");
		assertEquals(new Value.Numeric(new BigDecimal("1.23")), book.getCell("main!price").getValue());
		assertEquals(new Value.Bool(true), book.getCell("main!qty").getValue());
		assertEquals(new Value.DateTime(LocalDateTime.of(2026, 12, 26, 0, 0)), book.getCell("main!memo").getValue());
		reader.readValues(book, "sheet main\nmemo = \"123\"");
		assertEquals(new Value.Text("123"), book.getCell("main!memo").getValue());
	}

	/**
	 * Reader からも読め、閉じないこと。何も書いていなければ何もしないこと
	 */
	public void testReadValuesFromReader() throws IOException, TextReadException {
		Book book = quote();
		boolean[] closed = new boolean[1];
		new TextReader().readValues(book, new StringReader("sheet main\nqty = 5") {
			@Override
			public void close() {
				closed[0] = true;
				super.close();
			}
		});
		assertEquals("5", value(book, "main!qty"));
		assertFalse(closed[0]);
		new TextReader().readValues(book, "# コメントだけ\n");
		assertEquals("5", value(book, "main!qty"));
	}

	/**
	 * 形式の誤りと、ないシートをすべて知らせること
	 */
	public void testReadValuesFormatProblems() throws TextReadException {
		assertValueProblems(new TextReader(), """
				book b
				note = "new"
				note = "again"
				sheet main [precision = 5]
				price = 1 + 2
				qty = (5)
				memo = "x" [label = "メモ"]
				items@ = price
				rates# =
				  | 1 | 2 + 3 |
				rates#R01C1 = 1
				total = 1 2
				sub!x = 1
				sheet none
				y = 1
				sheet main
				""",
				"1:1 'book' cannot be written in input values",
				"3:1 'note' is already specified",
				"4:12 Expected only a sheet name after 'sheet'",
				"5:9 Expected a value but found a formula. Write a number, \"text\", TRUE, FALSE, DATE \"...\" or DATETIME \"...\"",
				"6:7 Expected a value but found a formula. Write a number, \"text\", TRUE, FALSE, DATE \"...\" or DATETIME \"...\"",
				"7:12 Attributes cannot be written in input values",
				"8:1 A group cannot be written in input values",
				"10:9 Expected a value but found a formula. Write a number, \"text\", TRUE, FALSE, DATE \"...\" or DATETIME \"...\"",
				"11:1 Row and column numbers start at 1, without leading zeros",
				"12:11 Unexpected '2'",
				"13:1 Cannot define a cell of another sheet here; write it under 'sheet sub'",
				"14:7 Sheet not found: none",
				"16:7 Sheet 'main' is already specified");
	}

	/**
	 * ないセルと式の入ったセルを、書いた位置を付けてすべて知らせること
	 */
	public void testReadValuesCellProblems() throws TextReadException {
		assertValueProblems(new TextReader(), """
				note = "new"
				sheet main
				price = 1
				  prise = 2
				total = 3
				rates#R2C1 = 4
				rates#R2C2 = 5
				rates#R3C1 = 6
				""",
				"4:3 main!prise: No such cell",
				"5:1 main!total: Cell has the formula '=price * qty + rates#R2C1', so a value cannot be put in it",
				"7:1 main!rates#R2C2: Cell has the formula '=price * 2', so a value cannot be put in it",
				"8:1 main!rates#R3C1: No such cell");
	}

	/**
	 * 見出しがなく Sheet1 もなければ、誤りを1回だけ知らせること
	 */
	public void testReadValuesWithoutDefaultSheet() throws TextReadException {
		Book book = read("sheet main\nprice = 1");
		try {
			new TextReader().readValues(book, "price = 2\nqty = 3");
			fail();
		} catch (TextReadException e) {
			assertEquals("line 1, column 1: Sheet not found: Sheet1", e.getMessage());
		}
		assertEquals("1", value(book, "main!price"));
	}

	/**
	 * keepFormulaErrors を指定していても、式の誤りは例外にすること
	 */
	public void testReadValuesIgnoresKeepFormulaErrors() throws TextReadException {
		assertValueProblems(new TextReader().keepFormulaErrors(true), "note = 1 2", "1:10 Unexpected '2'");
	}

	/**
	 * 再計算を止めている間は、値を入れるだけにすること
	 */
	public void testReadValuesWhileRecalcDisabled() throws TextReadException {
		Book book = quote();
		String before = value(book, "main!total");
		book.recalcDisable();
		new TextReader().readValues(book, "sheet main\nqty = 0");
		assertEquals("0", value(book, "main!qty"));
		assertEquals(before, value(book, "main!total"));
		book.recalcEnable();
		assertEquals(0, new BigDecimal("0.1").compareTo(book.getCell("main!total").getValue().asNumber()));
	}

}
