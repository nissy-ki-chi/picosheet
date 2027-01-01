package test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.io.JsonWriter;
import com.nissy_ki_chi.picosheet.io.TextReadException;
import com.nissy_ki_chi.picosheet.io.TextReader;
import com.nissy_ki_chi.picosheet.io.TextWriteException;
import com.nissy_ki_chi.picosheet.io.TextWriter;

import junit.framework.TestCase;

/**
 * TextWriter(テキスト形式での書き出し)のテスト(DESIGN.md 5.12)。
 */
public class TextWriterTest extends TestCase {

	private static String write(Book book) throws TextWriteException {
		return new TextWriter().write(book);
	}

	private static Book read(String text) throws TextReadException {
		return new TextReader().read(text);
	}

	/**
	 * 書き出して読み直すと、同じ内容になり、もう一度書き出しても同じ文字列になること
	 */
	private static Book roundTrip(Book book) throws TextWriteException, TextReadException {
		String text = write(book);
		Book copy = read(text);
		assertEquals(text, write(copy));
		assertEquals(new JsonWriter().write(book), new JsonWriter().write(copy));
		return copy;
	}

	/** 書けないものを「名前: 理由」の並びで返す */
	private static List<String> problems(Book book) {
		try {
			String text = write(book);
			fail("例外にならない: " + text);
			return null;
		} catch (TextWriteException e) {
			return e.getProblems().stream().map(Object::toString).toList();
		}
	}

	/**
	 * 名前の順に、決まった形で書くこと。既定値の属性は書かないこと
	 */
	public void testWholeBook() throws Exception {
		String expected = """
				book quote [label = "見積もり"]

				sheet main [precision = 10, rounding = HALF_UP, label = "計算"]
				discount =
				memo = "1行目の ""注意"" [a] | #b"
				price = 1200 [label = "単価"]
				total = price * 3 - discount
				empty@ =
				items@ = price, rates#R1C1, total [label = "項目"]
				rates# =
				  | 0.08 | "食品" |
				  | 0.10 | R1C1 * 2 |
				  | | TRUE |
				  [label = "税率"]

				sheet sub
				x = main!total * main!rates#R1C1
				""";
		Book book = read("""
				book quote [label = "見積もり"]
				sheet sub
				x = main!total * main!rates#R1C1   # コメント
				sheet main [label = "計算", rounding = HALF_UP, precision = 10]
				rates# =
				  | 0.08 | "食品"   |
				  | 0.10 | R1C1 * 2 |
				  |      | true     |
				  [label = "税率"]
				total = price * 3 - discount
				price = 1200 [label = "単価"]
				items@ = total, price, rates#R1C1  [label = "項目"]
				empty@ =
				memo = "1行目の ""注意"" [a] | #b"
				discount =
				""");
		assertEquals(expected, write(book));
		roundTrip(book);
	}

	/**
	 * シートのないブックと、空のシートも書けること
	 */
	public void testEmpty() throws Exception {
		Book book = new Book("b");
		assertEquals("book b\n", write(book));
		book.addSheet("s");
		assertEquals("book b\n\nsheet s\n", write(book));
		roundTrip(book);
	}

	/**
	 * 値の種類が、読み直しても変わらないこと
	 */
	public void testValues() throws Exception {
		Book book = new Book("b");
		Sheet s = book.addSheet("s");
		s.addCell("a").setNumberValue(new BigDecimal("-0.10"));
		s.addCell("b").setNumberValue(new BigDecimal("1E+20"));
		s.addCell("c").setNumberValue(new BigDecimal("1E-10"));
		s.addCell("d").setDateValue(LocalDate.of(2026, 12, 13));
		s.addCell("e").setDateTimeValue(LocalDateTime.of(2026, 12, 13, 9, 0, 0, 5_000_000));
		s.addCell("f").setBooleanValue(false);
		s.addCell("g").setTextValue("=1+2");
		s.addCell("h").setTextValue("");
		s.addCell("i").setTextValue(" 1200\t");
		assertEquals("""
				book b

				sheet s
				a = -0.10
				b = 100000000000000000000
				c = 0.0000000001
				d = DATE "2026-12-13"
				e = DATETIME "2026-12-13T09:00:00.005"
				f = FALSE
				g = "=1+2"
				h = ""
				i = " 1200\t"
				""", write(book));
		Book copy = roundTrip(book);
		for (Cell cell : s.getCells()) {
			assertEquals(cell.getName(), cell.getCellType(), copy.getSheet("s").getCell(cell.getName()).getCellType());
		}
	}

	/**
	 * 入力値は、あとから入れた今の値を書くこと
	 */
	public void testCurrentValue() throws Exception {
		Book book = read("sheet s\na = 1\nb = a + 1");
		new TextReader().readValues(book, "sheet s\na = 5");
		assertEquals("book Book1\n\nsheet s\na = 5\nb = a + 1\n", write(book));
	}

	/**
	 * 値だけの式は、括弧を付けて式のままにすること
	 */
	public void testLiteralFormulas() throws Exception {
		Book book = new Book("b");
		Sheet s = book.addSheet("s");
		s.addCell("a").setFormula("=5");
		s.addCell("b").setFormula("= -5 ");
		s.addCell("c").setFormula("=\"x(\"");
		s.addCell("d").setFormula("=(5)");
		s.addCell("e").setFormula("=-(5)");
		s.addCell("f").setFormula("=+5");
		s.addCell("g").setFormula("=8%");
		assertEquals("""
				book b

				sheet s
				a = (5)
				b = (-5)
				c = ("x(")
				d = (5)
				e = -(5)
				f = +5
				g = (8%)
				""", write(book));
		Book copy = roundTrip(book);
		for (Cell cell : copy.getSheet("s").getCells()) {
			assertEquals(cell.getName(), Cell.CellType.FORMULA, cell.getCellType());
		}
	}

	/**
	 * 式の途中の改行は、空白にすること
	 */
	public void testLineBreaksInFormula() throws Exception {
		Book book = new Book("b");
		book.addSheet("s").addCell("a").setFormula("=\n1\r\n+ 2 & \"x\"\n");
		assertEquals("book b\n\nsheet s\na = 1  + 2 & \"x\"\n", write(book));
		roundTrip(book);
	}

	/**
	 * ない名前や登録されていない関数を使う式も書き、keepFormulaErrors で読み直せること
	 */
	public void testFormulaErrors() throws Exception {
		Book book = new Book("b");
		Sheet s = book.addSheet("s");
		s.addCell("a").setFormula("=nothing + 1");
		s.addCell("b").setFormula("=NOFUNC(1)");
		s.addCell("c").setFormula("=1/0");
		String text = write(book);
		assertEquals("book b\n\nsheet s\na = nothing + 1\nb = NOFUNC(1)\nc = 1/0\n", text);
		Book copy = new TextReader().keepFormulaErrors(true).read(text);
		assertEquals(Value.ErrorKind.INVALID_REFERENCE, copy.getCell("s!a").getValue().asErrorKind());
		assertEquals(text, write(copy));
	}

	/**
	 * 再計算を止めている間も書けること
	 */
	public void testRecalcDisabled() throws Exception {
		Book book = new Book("b");
		book.recalcDisable();
		book.addSheet("s").addCell("a").setFormula("=1+2");
		assertEquals("book b\n\nsheet s\na = 1+2\n", write(book));
	}

	/**
	 * 有効桁数だけ、丸め方だけの指定も書くこと
	 */
	public void testMathContext() throws Exception {
		Book book = new Book("b");
		book.addSheet("p").setMathContext(new MathContext(0, RoundingMode.HALF_EVEN));
		book.addSheet("r").setMathContext(new MathContext(16, RoundingMode.DOWN));
		assertEquals("book b\n\nsheet p [precision = 0]\n\nsheet r [rounding = DOWN]\n", write(book));
		assertEquals(new MathContext(16, RoundingMode.DOWN), roundTrip(book).getSheet("r").getMathContext());
	}

	/**
	 * 行や列を挿入・削除したあとの式を書き出し、読み直しても同じ結果になること。#REF! はコメントとして読まれない
	 */
	public void testReferencesAfterInsertAndDelete() throws Exception {
		Book book = read("""
				sheet s
				t# =
				  | 1 | 2 |
				  | 3 | 4 |
				  | 5 | R2C1 |
				a = 1 + t#R2C1    # コメント
				b = t#R2C1
				c = SUM(t#R2C1:R2C2, t#)
				d = t#R3C1 * 2
				e = "#REF!"
				""");
		Table t = book.getSheet("s").getTable("t#");
		t.deleteRow(2);
		t.insertRow(1);
		assertEquals("""
				book b

				sheet s
				a = 1 + #REF!
				b = #REF!
				c = SUM(#REF!, t#)
				d = t#R3C1 * 2
				e = "#REF!"
				t# =
				  | | |
				  | 1 | 2 |
				  | 5 | #REF! |
				""".strip().replaceAll("(?s).*?sheet s", ""), write(book).strip().replaceAll("(?s).*?sheet s", ""));
		roundTrip(book);
		assertEquals("1", read("a = 1 # REF!").getCell("Sheet1!a").getValueString());
	}

	/**
	 * 書けないものを、書き出す順にすべて集めること
	 */
	public void testProblems() {
		Book book = new Book("b").setLabel("1\n2");
		Sheet s = book.addSheet("s").setLabel("\r");
		s.addCell("a").setTextValue("1\n2").setLabel("3\n4");
		s.addCell("b").setFormula("=1 +");
		s.addCell("c").setFormula("=\"1\n2\" & 3");
		s.addCell("d").setNumberValue(new BigDecimal("1234.5"));
		s.addCell("e").setNumberValue(new BigDecimal("1200"));
		s.addCell("f").setTextValue("\ud800");
		s.addCell("true").setNumberValue(1);
		s.addCell("z").setNumberValue(1);
		s.addGroup("g@").addCell("z").setLabel("\n");
		s.deleteCell("z");
		s.addTable("t#", 1, 2).setLabel("\n").getCell(1, 2).setTextValue("\n");
		s.setMathContext(new MathContext(3, RoundingMode.HALF_UP));
		book.addSheet("u").setMathContext(new MathContext(5, RoundingMode.UNNECESSARY));
		assertEquals(List.of(
				"b: Label contains a line break",
				"s: Label contains a line break",
				"s!a: Text contains a line break",
				"s!a: Label contains a line break",
				"s!b: Invalid formula: Formula ends unexpectedly",
				"s!c: Text in the formula contains a line break",
				"s!d: The number has more digits than the precision of the sheet (3)",
				"s!f: Text contains an unpaired surrogate",
				"s!true: 'true' cannot be used as a cell name",
				"s!g@: Label contains a line break",
				"s!t#R1C2: Text contains a line break",
				"s!t#: Label contains a line break",
				"u: Rounding mode UNNECESSARY cannot be written"), problems(book));
	}

}
