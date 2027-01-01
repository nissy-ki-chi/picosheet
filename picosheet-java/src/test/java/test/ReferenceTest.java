package test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Reference;
import com.nissy_ki_chi.picosheet.Reference.Kind;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;
import com.nissy_ki_chi.picosheet.io.JsonWriter;
import com.nissy_ki_chi.picosheet.io.TextReader;

import junit.framework.TestCase;

/**
 * 値の由来をたどる API(Cell.getReferences()、JsonWriter.writeTrace())のテスト(DESIGN.md 3.26)。
 */
public class ReferenceTest extends TestCase {

	private Book _book;
	private Sheet _sheet;

	@Override
	protected void setUp() {
		_book = new Book("b");
		_sheet = _book.addSheet("s");
	}

	private Cell formula(String name, String formula) {
		return _sheet.addCell(name).setFormula(formula);
	}

	/**
	 * 参照を1行ずつの文字列にします。使わなかった参照には -、見つからない参照には ? を付けます。
	 */
	private static String describe(Cell cell) {
		return cell.getReferences().stream()
				.map(r -> (r.used() ? "" : "-") + (r.found() ? "" : "?") + r.kind() + " " + r.text() + " " + r.position()
						+ " " + r.target() + " " + r.cells().stream().map(Cell::getFullyQualifiedName).toList())
				.collect(Collectors.joining("\n"));
	}

	private static String used(Cell cell) {
		return cell.getReferences().stream().map(r -> (r.used() ? "" : "-") + r.text()).collect(Collectors.joining(" "));
	}

	/**
	 * 参照を書かれた順に、書かれた回数だけ返すこと。別のシートと空のセルも返すこと
	 */
	public void testCells() {
		_sheet.addCell("a").setNumberValue(1);
		_sheet.addCell("empty");
		_book.addSheet("o").addCell("x").setNumberValue(2);
		assertEquals("CELL a 0 s!a [s!a]\nCELL o!x 4 o!x [o!x]\nCELL a 10 s!a [s!a]\nCELL empty 14 s!empty [s!empty]",
				describe(formula("f", "=a + o!x * a + empty")));
	}

	/**
	 * 値のセル、空のセル、参照のない式、読めない式では空のリストになること
	 */
	public void testNoReferences() {
		assertTrue(_sheet.addCell("e").getReferences().isEmpty());
		assertTrue(_sheet.addCell("n").setNumberValue(1).getReferences().isEmpty());
		assertTrue(formula("c", "1+2").getReferences().isEmpty());
		assertTrue(formula("bad", "n +* 2").getReferences().isEmpty());
		Cell cell = formula("f", "n");
		assertEquals(1, cell.getReferences().size());
		cell.setNumberValue(1);
		assertTrue(cell.getReferences().isEmpty());
	}

	/**
	 * グループと範囲は1つの参照にまとめ、相対参照は番号に直した名前を返すこと
	 */
	public void testAreas() {
		_sheet.addTable("t#", 2, 2);
		_sheet.addGroup("g@").addCell(_sheet.addCell("b")).addCell(_sheet.addCell("a"));
		assertEquals("GROUP g@ 4 s!g@ [s!b, s!a]\n"
				+ "TABLE t# 12 s!t# [s!t#R1C1, s!t#R1C2, s!t#R2C1, s!t#R2C2]\n"
				+ "TABLE t#RxC2 20 s!t#RxC2 [s!t#R1C2, s!t#R2C2]\n"
				+ "CELL t#R2C1 29 s!t#R2C1 [s!t#R2C1]",
				describe(formula("f", "SUM(g@)+SUM(t#)+SUM(t#RxC2)+ t#R2C1")));
		assertEquals("TABLE R1C1:RC1 4 s!t#R1C1:R2C1 [s!t#R1C1, s!t#R2C1]\nCELL R[-1]C2 14 s!t#R1C2 [s!t#R1C2]",
				describe(_sheet.getTable("t#").getCell(2, 2).setFormula("SUM(R1C1:RC1)+R[-1]C2")));
	}

	/**
	 * ないものへの参照も、探した名前を付けて返すこと
	 */
	public void testNotFound() {
		_sheet.addTable("t#", 2, 2);
		assertEquals("?CELL nai 0 s!nai []", describe(formula("a", "nai")));
		assertEquals("?CELL no!x 0 no!x []", describe(formula("b", "no!x")));
		assertEquals("?GROUP g@ 4 s!g@ []", describe(formula("c", "SUM(g@)")));
		assertEquals("?TABLE u# 4 s!u# []", describe(formula("d", "SUM(u#)")));
		assertEquals("?TABLE t#R1C1:R3C1 4 s!t#R1C1:R3C1 []", describe(formula("e", "SUM(t#R1C1:R3C1)")));
		assertEquals("?CELL t#R0C1 0 s!t#R0C1 []", describe(formula("f", "t#R0C1")));
		assertEquals("?CELL R[-1]C2 0 s!t#R0C2 []", describe(_sheet.getTable("t#").getCell(1, 1).setFormula("R[-1]C2")));
		_sheet.addCell("nai").setNumberValue(1);
		assertEquals("CELL nai 0 s!nai [s!nai]", describe(_sheet.getCell("a")));
	}

	/**
	 * 削除されたセルへの参照も返し、読んだかどうかを区別すること
	 */
	public void testDeleted() {
		_sheet.addTable("t#", 2, 1);
		_sheet.addCell("x").setBooleanValue(true);
		Cell sum = formula("sum", "t#R2C1+1");
		Cell choice = formula("choice", "IF(x, 1, t#R2C1)");
		_sheet.getTable("t#").deleteRow(2);
		assertEquals("?DELETED #REF! 0 null []", describe(sum));
		assertEquals("x -#REF!", used(choice));
		_sheet.getCell("x").setBooleanValue(false);
		assertEquals("x #REF!", used(choice));
	}

	/**
	 * 計算で読まなかった参照を区別し、値が変わると変わること
	 */
	public void testUsed() {
		_sheet.addCell("x").setBooleanValue(true);
		_sheet.addCell("a").setNumberValue(1);
		_sheet.addCell("z").setNumberValue(0);
		Cell choice = formula("choice", "IF(x, a, z) + a");
		assertEquals("x a -z a", used(choice));
		_sheet.getCell("x").setBooleanValue(false);
		assertEquals("x -a z a", used(choice));
		assertEquals("a -z", used(formula("e1", "IFERROR(a, z)")));
		assertEquals("a z z", used(formula("e2", "IFERROR(a/z, z)")));
		// 左がエラーなら、右は計算しない
		formula("err", "1/0");
		assertEquals("err -a", used(formula("f", "err + a")));
		// 名前を書き換えても、そのまま使える
		_sheet.renameCell("a", "long_name");
		assertEquals("x -long_name z long_name", used(choice));
	}

	/**
	 * 循環参照でも終わり、循環の相手が分かること。循環を読まない式は循環にならないこと
	 */
	public void testCircular() {
		_sheet.addCell("p").setNumberValue(1);
		Cell a = formula("a", "b + p");
		Cell b = formula("b", "p + a");
		assertEquals(ErrorKind.CIRCULAR_REFERENCE, a.getValue().asErrorKind());
		assertEquals("b -p", used(a));
		assertEquals("p a", used(b));
		assertEquals("s", used(formula("s", "s")));
		Cell n = formula("n", "IF(TRUE, 1, m)");
		formula("m", "n+1");
		assertEquals("-m", used(n));
	}

	/**
	 * 再計算を止めている間は、今ある値を計算したときのものを返すこと
	 */
	public void testRecalcDisabled() {
		_sheet.addCell("x").setBooleanValue(true);
		_sheet.addCell("a").setNumberValue(1);
		_sheet.addCell("z").setNumberValue(0);
		Cell choice = formula("choice", "IF(x, a, z)");
		_book.recalcDisable();
		_sheet.getCell("x").setBooleanValue(false);
		Cell late = formula("late", "a");
		assertEquals("x a -z", used(choice));
		assertEquals("-a", used(late));
		_book.recalcEnable();
		assertEquals("x -a z", used(choice));
		assertEquals("a", used(late));
	}

	/**
	 * 返したものは変更できず、あとでグループを変えても変わらないこと
	 */
	public void testSnapshot() {
		_sheet.addGroup("g@").addCell(_sheet.addCell("a"));
		List<Reference> references = formula("f", "SUM(g@)").getReferences();
		_sheet.getGroup("g@").addCell(_sheet.addCell("b"));
		assertEquals(Kind.GROUP, references.get(0).kind());
		assertEquals(1, references.get(0).cells().size());
		try {
			references.get(0).cells().clear();
			fail();
		} catch (UnsupportedOperationException e) {
			// OK
		}
		try {
			references.clear();
			fail();
		} catch (UnsupportedOperationException e) {
			// OK
		}
	}

	/**
	 * 繰り返せば、元の入力までたどれること
	 */
	public void testFollow() {
		_sheet.addCell("price").setNumberValue(1200);
		_sheet.addCell("qty").setNumberValue(3);
		formula("unit", "price/qty");
		Set<Cell> seen = new LinkedHashSet<>();
		Deque<Cell> queue = new ArrayDeque<>(List.of(formula("total", "unit*2")));
		while (!queue.isEmpty()) {
			Cell cell = queue.poll();
			if (seen.add(cell)) {
				cell.getReferences().stream().filter(Reference::used).forEach(r -> queue.addAll(r.cells()));
			}
		}
		assertEquals(List.of("total", "unit", "price", "qty"), seen.stream().map(Cell::getName).toList());
	}

	private String trace(String... names) {
		return new JsonWriter().writeTrace(_book, List.of(names));
	}

	private static int count(String text, String part) {
		return text.split(part, -1).length - 1;
	}

	/**
	 * 元の入力までを JSON にし、読まなかった参照の先は書かないこと
	 */
	public void testTrace() {
		_sheet.addCell("x").setBooleanValue(true);
		_sheet.addCell("a").setNumberValue(1);
		_sheet.addCell("z").setNumberValue(0);
		formula("f", "IF(x, a, z)");
		assertEquals("{\"s!f\":{\"formula\":\"=IF(x, a, z)\",\"value\":1,\"references\":["
				+ "{\"text\":\"x\",\"position\":3,\"target\":\"s!x\",\"found\":true,\"used\":true},"
				+ "{\"text\":\"a\",\"position\":6,\"target\":\"s!a\",\"found\":true,\"used\":true},"
				+ "{\"text\":\"z\",\"position\":9,\"target\":\"s!z\",\"found\":true,\"used\":false}]},"
				+ "\"s!x\":{\"value\":true},\"s!a\":{\"value\":1}}", trace("s!f"));
		assertEquals("{\"s!a\":{\"value\":1}}", trace("s!a", "s!a"));
	}

	/**
	 * グループには中のセルの名前を書き、範囲には書かないこと。中のセルはどちらもたどること
	 */
	public void testTraceAreas() {
		_sheet.addTable("t#", 2, 1);
		_sheet.addGroup("g@").addCell(_sheet.addCell("b").setNumberValue(2)).addCell(_sheet.addCell("a").setNumberValue(1));
		formula("f", "SUM(g@, t#)");
		assertEquals("{\"s!f\":{\"formula\":\"=SUM(g@, t#)\",\"value\":3,\"references\":["
				+ "{\"text\":\"g@\",\"position\":4,\"target\":\"s!g@\",\"found\":true,\"used\":true,\"cells\":[\"s!a\",\"s!b\"]},"
				+ "{\"text\":\"t#\",\"position\":8,\"target\":\"s!t#\",\"found\":true,\"used\":true}]},"
				+ "\"s!b\":{\"value\":2},\"s!a\":{\"value\":1},\"s!t#R1C1\":{\"value\":null},\"s!t#R2C1\":{\"value\":null}}",
				trace("s!f"));
		assertEquals("{\"s!a\":{\"value\":1},\"s!b\":{\"value\":2}}", trace("s!g@"));
		assertEquals(trace("s!t#"), trace("s!t#R1C1", "s!t#R2C1"));
		assertEquals(5, count(trace("s"), "\"value\""));
	}

	/**
	 * 循環していても終わり、各セルを1回だけ書くこと。同じセルを何度も参照しても大きくならないこと
	 */
	public void testTraceLoopAndSharing() {
		formula("a", "b");
		formula("b", "a");
		assertEquals(2, count(trace("s!a"), "\"formula\""));
		_sheet.addCell("d0").setNumberValue(1);
		for (int i = 1; i <= 100; i++) {
			formula("d" + i, "d" + (i - 1) + "-d" + (i - 1));
		}
		assertEquals(100, count(trace("s!d100"), "\"formula\""));
	}

	/**
	 * 長くつながっていても、たどれること
	 */
	public void testTraceLongChain() {
		_book.recalcDisable();
		_sheet.addCell("c0").setNumberValue(1);
		for (int i = 1; i <= 20000; i++) {
			formula("c" + i, "c" + (i - 1) + "+1");
		}
		_book.recalcEnable();
		assertTrue(trace("s!c20000").endsWith("\"s!c0\":{\"value\":1}}"));
	}

	/**
	 * ない名前は、まとめて例外にすること
	 */
	public void testTraceNotFound() {
		_sheet.addTable("t#", 1, 1);
		try {
			trace("s!nai", "no", "s!t#R2C1", "s!t#R99999999999C1", "s!t#R1C1");
			fail();
		} catch (ReferenceNotFoundException e) {
			assertEquals(4, e.getMessage().split("\n").length);
		}
	}

	/**
	 * 見つからない参照、#REF!、読めない式も書けること
	 */
	public void testTraceErrors() {
		_sheet.addTable("t#", 2, 1);
		formula("f", "t#R2C1 + nai");
		_sheet.getTable("t#").deleteRow(2);
		String json = trace("s!f");
		assertTrue(json, json.contains("{\"text\":\"#REF!\",\"position\":0,\"target\":null,\"found\":false,\"used\":true},"
				+ "{\"text\":\"nai\",\"position\":8,\"target\":\"s!nai\",\"found\":false,\"used\":false}]"));
		formula("bad", "1+*");
		assertTrue(trace("s!bad").endsWith("\"references\":[]}}"));
	}

	/**
	 * シートのセルの一覧に、テーブルの中のセルも名前の順に含まれること(旧 #28)
	 */
	public void testSheetCells() throws Exception {
		Book book = new TextReader().read("sheet s\nz = 1\na = 2\nt# =\n | 1 | 2 |\n");
		Sheet sheet = book.getSheet("s");
		assertEquals(List.of("a", "t#R1C1", "t#R1C2", "z"), sheet.getCellNames());
		assertEquals(sheet.getCellNames(), sheet.getCells().stream().map(Cell::getName).toList());
		assertTrue(sheet.cellExists("t#R1C2"));
		assertTrue(sheet.cellExists("s!t#R1C2"));
		assertSame(sheet.getCell("t#R1C2"), sheet.getCell("s!t#R1C2"));
		assertFalse(sheet.cellExists("t#R1C3"));
		assertFalse(sheet.cellExists("t#R0C1"));
		assertFalse(sheet.cellExists("t#R99999999999C1"));
		assertFalse(sheet.cellExists("u#R1C1"));
		Cell inTable = sheet.getCell("t#R1C1");
		assertTrue(sheet.cellExists(inTable));
		assertFalse(sheet.cellExists((Cell) null));
		sheet.deleteTable("t#");
		assertFalse(sheet.cellExists(inTable));
		assertEquals(List.of("a", "z"), sheet.getCellNames());
	}

}
