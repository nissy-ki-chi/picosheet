package test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.nissy_ki_chi.picosheet.FunctionRegistry;
import com.nissy_ki_chi.picosheet.cli.PsheetCommand;

import junit.framework.TestCase;

/**
 * コマンド psheet のテスト(DESIGN.md 6)。
 */
public class PsheetCommandTest extends TestCase {

	private static final String QUOTE = """
			sheet main
			qty = 3
			price = 1200
			subtotal = price * qty
			unit = subtotal / qty
			name = "りんご"
			items@ = qty, price
			rates# =
			  | 0.08 | 1 / qty |
			sheet result
			total = main!subtotal
			""";

	private Path _dir;
	private String _quote;
	private String _out;
	private String _err;

	@Override
	protected void setUp() throws IOException {
		_dir = Files.createTempDirectory("psheet");
		_quote = file("quote.psheet", QUOTE);
	}

	@Override
	protected void tearDown() throws IOException {
		try (Stream<Path> files = Files.walk(_dir)) {
			for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(path);
			}
		}
	}

	private String file(String name, String text) throws IOException {
		return Files.writeString(_dir.resolve(name), text).toString();
	}

	private int run(String... args) {
		return runWithInput("", args);
	}

	private int runWithInput(String input, String... args) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ByteArrayOutputStream err = new ByteArrayOutputStream();
		int status = PsheetCommand.run(List.of(args), new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
				new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
		_out = out.toString(StandardCharsets.UTF_8);
		_err = err.toString(StandardCharsets.UTF_8);
		return status;
	}

	private void assertResult(int expectedStatus, String expectedOut, String expectedErr, int status) {
		assertEquals(expectedErr, _err);
		assertEquals(expectedOut, _out);
		assertEquals(expectedStatus, status);
	}

	/**
	 * 使い方の誤りは、説明と使い方を標準エラーに出すこと
	 */
	private void assertUsageError(String message, String... args) {
		int status = run(args);
		assertTrue(_err, _err.startsWith("psheet: " + message + "\nUsage:\n"));
		assertEquals("", _out);
		assertEquals(2, status);
	}

	/**
	 * 何も指定しなければ、すべてのシートを JSON で出すこと。最後は \n 1つ
	 */
	public void testCalcAll() {
		assertResult(0, "{\"main\":{\"name\":\"りんご\",\"price\":1200,\"qty\":3,\"subtotal\":3600,\"unit\":1200,"
				+ "\"items@\":{\"price\":1200,\"qty\":3},\"rates#\":[[0.08,0.3333333333333333]]},"
				+ "\"result\":{\"total\":3600}}\n", "", run("calc", _quote));
	}

	/**
	 * 入力値を入れて計算し、指定したものだけを、指定した順に出すこと。指定は定義の前にも書けること
	 */
	public void testValuesAndGet() throws IOException {
		String values = file("input.psheet", "sheet main\nqty = 5\n");
		assertResult(0, "{\"result\":{\"total\":6000},\"main\":{\"qty\":5,\"items@\":{\"price\":1200,\"qty\":5}}}\n", "",
				run("calc", "--get", "result", _quote, "--values", values, "--get", "main!qty", "--get", "main!items@"));
	}

	public void testTrace() {
		assertResult(0, "{\"main!subtotal\":{\"formula\":\"=price * qty\",\"value\":3600,\"references\":["
				+ "{\"text\":\"price\",\"position\":0,\"target\":\"main!price\",\"found\":true,\"used\":true},"
				+ "{\"text\":\"qty\",\"position\":8,\"target\":\"main!qty\",\"found\":true,\"used\":true}]},"
				+ "\"main!price\":{\"value\":1200},\"main!qty\":{\"value\":3}}\n", "",
				run("calc", _quote, "--trace", "--get", "main!subtotal"));
	}

	/**
	 * 名前を指定しない --trace は、すべてのシートを出すこと
	 */
	public void testTraceAll() {
		assertEquals(0, run("calc", _quote, "--trace"));
		assertTrue(_out, _out.contains("\"result!total\":") && _out.contains("\"main!rates#R1C2\":"));
	}

	/**
	 * 定義も入力値も、標準入力から読めること
	 */
	public void testStandardInput() {
		assertResult(0, "{\"result\":{\"total\":3600}}\n", "", runWithInput(QUOTE, "calc", "-", "--get", "result"));
		assertResult(0, "{\"result\":{\"total\":8400}}\n", "",
				runWithInput("sheet main\nqty = 7", "calc", _quote, "--values", "-", "--get", "result"));
		assertResult(3, "", "<stdin>:1:5: Reference not found: b\n", runWithInput("a = b", "calc", "-"));
		assertUsageError("only one of the definition and --values can be -", "calc", "-", "--values", "-");
	}

	/**
	 * --output は標準出力の代わりにファイルに書き、すでにあれば上書きすること
	 */
	public void testOutput() throws IOException {
		String output = file("out.json", "old old old old old old old old old old");
		assertResult(0, "", "", run("calc", _quote, "--get", "main!name", "--output", output));
		assertEquals("{\"main\":{\"name\":\"りんご\"}}\n", Files.readString(Path.of(output)));
	}

	/**
	 * 誤りがあれば、--output のファイルを作らず、すでにあるものも変えないこと
	 */
	public void testOutputIsKeptOnError() throws IOException {
		String output = file("out.json", "old");
		assertEquals(3, run("calc", _quote, "--get", "nothing", "--output", output));
		assertEquals("old", Files.readString(Path.of(output)));
		Path missing = _dir.resolve("new.json");
		assertEquals(3, run("calc", _quote, "--get", "nothing", "--output", missing.toString()));
		assertFalse(Files.exists(missing));
	}

	/**
	 * 定義や入力のファイルを、結果で上書きしないこと
	 */
	public void testOutputDoesNotOverwriteInput() throws IOException {
		String sameFile = _dir.resolve(".").resolve("quote.psheet").toString();
		assertResult(2, "", "psheet: --output would overwrite " + _quote + "\n", run("calc", _quote, "--output", sameFile));
		assertEquals(QUOTE, Files.readString(Path.of(_quote)));
		String values = file("input.psheet", "sheet main\nqty = 5\n");
		assertEquals(2, run("calc", _quote, "--values", values, "--output", values));
		assertEquals("sheet main\nqty = 5\n", Files.readString(Path.of(values)));
	}

	/**
	 * 定義の誤りは、ファイル名と行と桁を付けてすべて出し、入力は読まないこと
	 */
	public void testDefinitionErrors() throws IOException {
		String definition = file("bad.psheet", "a = b\nc = d + 1\n");
		String values = file("input.psheet", "nothing = 1\n");
		for (String command : new String[] { "calc", "check" }) {
			assertResult(3, "", definition + ":1:5: Reference not found: b\n" + definition + ":2:5: Reference not found: d\n",
					run(command, definition, "--values", values));
		}
	}

	/**
	 * 入力の誤りには、入力のファイル名を付けること
	 */
	public void testValuesErrors() throws IOException {
		String values = file("input.psheet", "sheet main\nsubtotal = 1\n");
		for (String command : new String[] { "calc", "check" }) {
			assertEquals(3, run(command, _quote, "--values", values));
			assertEquals("", _out);
			assertTrue(_err, _err.startsWith(values + ":2:1: "));
		}
	}

	/**
	 * ない名前は、すべて知らせること。--trace でも同じ
	 */
	public void testUnknownNames() {
		String[] names = { "nothing", "main!nothing", "main!rates#R9C1", "main!rates#R99999999999C1", "main!a!b", "" };
		StringBuilder expected = new StringBuilder();
		String[] args = new String[2 + names.length * 2];
		args[0] = "calc";
		args[1] = _quote;
		for (int i = 0; i < names.length; i++) {
			args[2 + i * 2] = "--get";
			args[3 + i * 2] = names[i];
			expected.append("psheet: No such sheet, cell, group or table: ").append(names[i]).append('\n');
		}
		assertResult(3, "", expected.toString(), run(args));
		String[] trace = java.util.Arrays.copyOf(args, args.length + 1);
		trace[args.length] = "--trace";
		assertResult(3, "", expected.toString(), run(trace));
	}

	/**
	 * 出したものの中にエラー値があれば、JSON を出したうえで 4 を返すこと
	 */
	public void testErrorValue() throws IOException {
		String values = file("input.psheet", "sheet main\nqty = 0\n");
		assertEquals(4, run("calc", _quote, "--values", values));
		assertTrue(_out, _out.contains("\"unit\":{\"error\":\"DIVIDE_BY_ZERO\""));
		assertEquals("", _err);
		for (String name : new String[] { "main", "main!unit", "main!rates#", "main!rates#R1C2" }) {
			assertEquals(name, 4, run("calc", _quote, "--values", values, "--get", name));
			assertEquals(name, 4, run("calc", _quote, "--values", values, "--get", name, "--trace"));
		}
		String group = file("group.psheet", "a = 1/0\ng@ = a\n");
		assertEquals(4, run("calc", group, "--get", "Sheet1!g@"));
	}

	/**
	 * 出していないセルのエラー値は、終了コードに影響しないこと
	 */
	public void testErrorValueOutsideOfResult() throws IOException {
		String values = file("input.psheet", "sheet main\nqty = 0\n");
		for (String name : new String[] { "result", "main!subtotal", "main!items@", "main!rates#R1C1" }) {
			assertEquals(name, 0, run("calc", _quote, "--values", values, "--get", name));
		}
	}

	/**
	 * check は、誤りがなければ何も出さず、エラー値も知らせないこと
	 */
	public void testCheck() throws IOException {
		assertResult(0, "", "", run("check", _quote));
		assertResult(0, "", "", run("check", file("empty.psheet", "a = 1 / b\nb =\n")));
	}

	/**
	 * check は、循環参照を警告として知らせ、終了コードは 0 のままにすること
	 */
	public void testCheckWarnsCircularReference() throws IOException {
		String definition = file("loop.psheet", "a = b\nb = a\nc = a + 1\n");
		assertEquals(0, run("check", definition));
		assertEquals("", _out);
		List<String> lines = _err.lines().toList();
		assertEquals(_err, 2, lines.size());
		assertTrue(_err, lines.get(0).startsWith(definition + ": warning: Sheet1!a: Circular reference: "));
		assertTrue(_err, lines.get(1).startsWith(definition + ": warning: Sheet1!b: Circular reference: "));
		assertEquals(4, run("calc", definition));
		assertEquals("", _err);
	}

	/**
	 * ブックの上限を超えたときは 3 を返すこと
	 */
	public void testLimit() throws IOException {
		String wide = "|" + " |".repeat(1001) + "\n";
		String definition = file("big.psheet", "t# =\n" + wide.repeat(1000));
		assertResult(3, "", definition + ": The book would have more than 1000000 cells\n", run("check", definition));
	}

	/**
	 * BOM は読み飛ばし、UTF-8 でないファイルは文字を置き換えずに誤りにすること
	 */
	public void testEncoding() throws IOException {
		String bom = file("bom.psheet", "\uFEFFname = \"梨\"\n");
		assertResult(0, "{\"Sheet1\":{\"name\":\"梨\"}}\n", "", run("calc", bom));
		Path sjis = Files.write(_dir.resolve("sjis.psheet"), "name = \"梨\"\n".getBytes("MS932"));
		assertResult(3, "", sjis + ": not valid UTF-8\n", run("calc", sjis.toString()));
	}

	public void testUnreadableAndUnwritableFiles() {
		String missing = _dir.resolve("missing.psheet").toString();
		assertResult(2, "", "psheet: cannot read " + missing + ": no such file or folder\n", run("calc", missing));
		assertResult(2, "", "psheet: cannot read " + missing + ": no such file or folder\n",
				run("check", _quote, "--values", missing));
		// フォルダは読むことも書くこともできない
		assertEquals(2, run("calc", _dir.toString()));
		assertEquals(2, run("calc", _quote, "--output", _dir.toString()));
		assertEquals(2, run("calc", "a\0b"));
		assertEquals("psheet: invalid file name: a\0b\n", _err);
	}

	/**
	 * 標準出力に書けなかったら、成功にしないこと
	 */
	public void testClosedStandardOutput() {
		PrintStream broken = new PrintStream(new OutputStream() {
			@Override
			public void write(int b) throws IOException {
				throw new IOException("closed");
			}
		});
		PrintStream err = new PrintStream(new ByteArrayOutputStream());
		assertEquals(2, PsheetCommand.run(List.of("calc", _quote), new ByteArrayInputStream(new byte[0]), broken, err));
	}

	public void testUsageErrors() {
		assertUsageError("no command");
		assertUsageError("unknown command: run", "run", _quote);
		assertUsageError("no definition", "calc");
		assertUsageError("guide takes no arguments: tables", "guide", "tables");
		assertUsageError("more than one definition: b", "calc", "a", "b");
		assertUsageError("unknown option for calc: --cells", "calc", _quote, "--cells", "a");
		assertUsageError("unknown option for check: --get", "check", _quote, "--get", "result");
		assertUsageError("--get needs a value", "calc", _quote, "--get");
		assertUsageError("--get needs a value", "calc", _quote, "--get", "--trace");
		assertUsageError("--values can be given only once", "calc", _quote, "--values", "a", "--values", "b");
		assertUsageError("--output can be given only once", "calc", _quote, "--output", "a", "--output", "b");
		assertUsageError("--output needs a file name", "calc", _quote, "--output", "-");
	}

	private static String between(String text, String start, String end) {
		int from = text.indexOf(start);
		assertTrue(start, from >= 0);
		int to = text.indexOf(end, from + start.length());
		assertTrue(end, to >= 0);
		return text.substring(from + start.length(), to);
	}

	/**
	 * guide に載せた例が、書いてあるとおりに動くこと
	 */
	public void testGuideExample() throws IOException {
		assertEquals(0, run("guide"));
		assertEquals("", _err);
		String guide = _out;
		assertFalse(guide.contains("\r"));
		String definition = file("guide.psheet", between(guide, "quote.psheet (the definition):\n", "\ninput.psheet"));
		String values = file("guide-input.psheet", between(guide, "input.psheet (the input values):\n", "\nRun:"));
		assertEquals(0, run("calc", definition, "--values", values, "--get", "result"));
		assertTrue(_out, guide.contains("\n  " + _out));
	}

	/**
	 * guide に載せたセルの書き方が、そのまま読めること
	 */
	public void testGuideCells() {
		run("guide");
		// 説明は、2つ以上の空白の後に書いてある
		String cells = between(_out, "2. CELLS\n\n", "\n\n  Names use").lines()
				.filter(line -> line.contains(" = ") || line.contains(" =  "))
				.map(line -> line.strip().replaceAll("(= \\S.*?|=) {2,}\\S.*$", "$1") + "\n").reduce("", String::concat);
		assertEquals(cells, 0, runWithInput(cells + "qty = 2\nlater = start + 1.5/24\ndays = start - due\n", "calc", "-"));
		for (String expected : new String[] { "\"rate\":0.08", "\"total\":2400", "\"memo\":null", "\"ok\":true",
				"\"start\":{\"datetime\":\"2026-12-31T09:30:00.000\"}", "\"later\":{\"datetime\":\"2026-12-31T11:00:00.000\"}",
				"\"days\":0.3958333333333333" }) {
			assertTrue(expected + " " + _out, _out.contains(expected));
		}
	}

	private void assertGuideCheck(String expectedMessage, String definition, String values) throws IOException {
		int status = runWithInput(values, "calc", definition, "--values", "-", "--get", "Sheet1!pay");
		assertEquals(_out, 4, status);
		assertTrue(_out, _out.startsWith("{\"Sheet1\":{\"pay\":{\"error\":\"USER_ERROR\",\"origin\":\"Sheet1!ok\","
				+ "\"message\":\"" + expectedMessage + "\","));
	}

	/**
	 * guide に載せた入力の検査の例が、誤った入力を見つけること
	 */
	public void testGuideInputCheck() throws IOException {
		run("guide");
		String guide = _out;
		String check = between(guide, "condition of the results:\n\n", "\n\n  ISDATE, ISNUMBER");
		String minutes = between(guide, "units or compare it:\n", "\n");
		String definition = file("check.psheet", "start =\nend =\nvehicle =\nrates# =\n | \"car\" | 200 |\n | \"truck\" | 500 |\n"
				+ minutes + "\nfee = ROUNDUP(minutes / 30, 0) * VLOOKUP(vehicle, rates#, 2, FALSE)\n" + check + "\n");
		String start = "start = DATETIME \"2026-12-31T09:10\"\n";
		String end = "end = DATETIME \"2026-12-31T11:40\"\n";
		// ちょうど150分。ROUND がないと 6 単位になる
		assertResult(0, "{\"Sheet1\":{\"pay\":1000}}\n", "",
				runWithInput(start + end + "vehicle = \"car\"", "calc", definition, "--values", "-", "--get", "Sheet1!pay"));
		assertGuideCheck("start and end must be DATETIME", definition, "");
		assertGuideCheck("start and end must be DATETIME", definition, start + "vehicle = \"car\"");
		assertGuideCheck("start and end must be DATETIME", definition, start + "end = \"2026-12-31T11:40\"\nvehicle = \"car\"");
		assertGuideCheck("end is before start", definition, start + "end = DATETIME \"2026-12-31T09:09\"\nvehicle = \"car\"");
		assertGuideCheck("unknown vehicle: bike", definition, start + end + "vehicle = \"bike\"");
		assertGuideCheck("unknown vehicle: c*", definition, start + end + "vehicle = \"c*\"");
		assertGuideCheck("unknown vehicle: ", definition, start + end);
	}

	/**
	 * guide に載せた、時刻の差の誤差の例が本当に起きること
	 */
	public void testGuideTimeDifference() {
		run("guide");
		assertTrue(_out, _out.contains("  150.0000000000001)."));
		runWithInput("a = DATETIME \"2026-12-31T09:10\"\nb = DATETIME \"2026-12-31T11:40\"\nm = (b - a) * 24 * 60\n", "calc", "-");
		assertTrue(_out, _out.contains("\"m\":150.0000000000001"));
	}

	/**
	 * guide の関数の一覧が、組み込みの関数と一致すること
	 */
	public void testGuideFunctions() {
		run("guide");
		String section = between(_out, "7. FUNCTIONS\n", "There are no others");
		TreeSet<String> listed = new TreeSet<>();
		for (String word : section.split("[^A-Z]+(?![a-z])|[A-Z][a-z]+")) {
			if (word.length() > 1) {
				listed.add(word);
			}
		}
		assertEquals(FunctionRegistry.withBuiltins().names(), listed);
	}

	public void testHelpAndVersion() {
		assertEquals(0, run("--help"));
		assertTrue(_out, _out.contains("psheet calc ") && _out.contains("Exit status:"));
		assertEquals(0, run("calc", "--help"));
		assertEquals(0, run("--version"));
		assertTrue(_out, _out.startsWith("Picosheet "));
	}

}
