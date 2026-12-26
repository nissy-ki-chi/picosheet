package test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.io.JsonWriter;
import com.nissy_ki_chi.picosheet.io.TextReadException;
import com.nissy_ki_chi.picosheet.io.TextReader;

import junit.framework.TestCase;

/**
 * JsonWriter(JSON での出力)のテスト(DESIGN.md 5.9)。
 */
public class JsonWriterTest extends TestCase {

	private static Book quote() throws TextReadException {
		return new TextReader().read("""
				sheet main
				qty = 3
				price = 1200
				subtotal = price * qty
				items@ = qty, price
				rates# =
				  | 0.08 | "食品" |
				  | 0.10 | price * 2 |
				sheet result
				total = main!subtotal
				count = main!qty
				""");
	}

	private static String write(Book book, String... names) {
		return new JsonWriter().write(book, Arrays.asList(names));
	}

	/**
	 * すべてのシートを名前の順に入れ子にし、中をセル、グループ、テーブルの順に、それぞれ名前の順で書くこと
	 */
	public void testAll() throws TextReadException {
		assertEquals("{\"main\":{\"price\":1200,\"qty\":3,\"subtotal\":3600,"
				+ "\"items@\":{\"price\":1200,\"qty\":3},"
				+ "\"rates#\":[[0.08,\"食品\"],[0.10,2400]]},"
				+ "\"result\":{\"count\":3,\"total\":3600}}", new JsonWriter().write(quote()));
	}

	/**
	 * 出力用のシートだけを指定でき、入力を変えると結果も変わること
	 */
	public void testSheet() throws TextReadException {
		Book book = quote();
		assertEquals("{\"result\":{\"count\":3,\"total\":3600}}", write(book, "result"));
		new TextReader().readValues(book, "sheet main\nqty = 5");
		assertEquals("{\"result\":{\"count\":5,\"total\":6000}}", write(book, "result"));
	}

	/**
	 * セル・グループ・テーブル・テーブルの中のセルを指定でき、指定した順に書くこと
	 */
	public void testNames() throws TextReadException {
		assertEquals("{\"result\":{\"total\":3600},"
				+ "\"main\":{\"rates#R2C2\":2400,\"qty\":3,\"rates#\":[[0.08,\"食品\"],[0.10,2400]],"
				+ "\"items@\":{\"price\":1200,\"qty\":3}}}",
				write(quote(), "result!total", "main!rates#R2C2", "main!qty", "main!rates#", "main!items@"));
	}

	/**
	 * 指定が重なっても、同じ名前は1回だけ書くこと
	 */
	public void testOverlap() throws TextReadException {
		assertEquals("{\"result\":{\"total\":3600,\"count\":3},\"main\":{\"qty\":3}}",
				write(quote(), "result!total", "main!qty", "result", "result!total"));
	}

	/**
	 * 何も指定しなければ空のオブジェクト、空のシートは空のオブジェクトになること
	 */
	public void testEmpty() {
		Book book = new Book("b");
		assertEquals("{}", new JsonWriter().write(book));
		book.addSheet("s").addGroup("g@");
		assertEquals("{\"s\":{\"g@\":{}}}", new JsonWriter().write(book));
		assertEquals("{}", write(book));
	}

	/**
	 * ない名前を、すべて集めて例外にすること
	 */
	public void testNotFound() throws TextReadException {
		List<String> missing = Arrays.asList("total", "none!x", "main!none", "main!none@", "main!none#", "main!rates#R3C1",
				"main!rates#R0C1", "main!rates#R99999999999C1", "main!main!qty", "main!", "", null);
		String[] names = new String[missing.size() + 1];
		names[0] = "main!qty";
		for (int i = 0; i < missing.size(); i++) {
			names[i + 1] = missing.get(i);
		}
		try {
			write(quote(), names);
			fail();
		} catch (ReferenceNotFoundException e) {
			StringBuilder expected = new StringBuilder();
			missing.forEach(name -> expected.append("No such sheet, cell, group or table: ").append(name).append('\n'));
			assertEquals(expected.toString().stripTrailing(), e.getMessage().stripTrailing());
		}
	}

	/**
	 * 値の種類ごとの書き方
	 */
	public void testValues() throws TextReadException {
		Book book = new TextReader().read("""
				a = -0.50
				b = TRUE
				c =
				d = DATE "2026-12-13"
				e = 2 + 1/0
				f = e + 1
				""");
		assertEquals("{\"Sheet1\":{\"a\":-0.50,\"b\":true,\"c\":null,\"d\":{\"datetime\":\"2026-12-13T00:00:00.000\"},"
				+ "\"e\":{\"error\":\"DIVIDE_BY_ZERO\",\"origin\":\"Sheet1!e\",\"message\":\"Division by zero\",\"position\":4},"
				+ "\"f\":{\"error\":\"DIVIDE_BY_ZERO\",\"origin\":\"Sheet1!e\",\"message\":\"Division by zero\",\"position\":4}}}",
				new JsonWriter().write(book));
	}

	/**
	 * 数値を指数表記にしないこと
	 */
	public void testPlainNumber() {
		Book book = new Book("b");
		book.addSheet("s").addCell("big").setNumberValue(new BigDecimal("1E+20"));
		book.getSheet("s").addCell("small").setNumberValue(new BigDecimal("1E-10"));
		assertEquals("{\"s\":{\"big\":100000000000000000000,\"small\":0.0000000001}}", new JsonWriter().write(book));
	}

	/**
	 * 文字列の中の特別な文字を、JSON で読める形にすること
	 */
	public void testStringEscape() {
		Book book = new Book("b");
		book.addSheet("s").addCell("t").setTextValue("\"\\/\n\r\t\u0001あ😀\uD800");
		assertEquals("{\"s\":{\"t\":\"\\\"\\\\/\\n\\r\\t\\u0001あ😀\\ud800\"}}", new JsonWriter().write(book));
	}

}
