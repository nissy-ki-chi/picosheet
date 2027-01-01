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
package com.nissy_ki_chi.picosheet.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.LimitExceededException;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.io.JsonWriter;
import com.nissy_ki_chi.picosheet.io.TextReadException;
import com.nissy_ki_chi.picosheet.io.TextReader;

/**
 * コマンド <code>psheet</code> の中身です(DESIGN.md 6)。<br>
 * 引数と入出力を受け取って終了コードを返すので、JVM を起動せずにテストできます。
 */
public final class PsheetCommand {

	/** 成功 */
	public static final int OK = 0;
	// 1 は、捕まえていない例外で JVM が返すので、ここでは使わない
	/** 使い方の誤り。読めないファイルと書けない出力先も含む */
	public static final int USAGE_ERROR = 2;
	/** 定義か入力の誤り。ない名前を出そうとしたときと、ブックの上限を超えたときも含む */
	public static final int INPUT_ERROR = 3;
	/** 計算できたが、出したものの中にエラー値がある */
	public static final int ERROR_VALUE = 4;

	/** 標準入力を表すファイル名 */
	private static final String STDIN = "-";

	private static final String USAGE = """
			Usage:
			  psheet calc  <definition> [--values <file>] [--get <name>]... [--trace] [--output <file>]
			  psheet check <definition> [--values <file>]
			  psheet guide
			  psheet --help
			  psheet --version
			""";

	private static final String HELP = "Calculate Picosheet definitions (.psheet) and print the results as JSON.\n\n" + USAGE + """

			Commands:
			  calc             Calculate the definition and print the values as JSON.
			  check            Report problems in the definition. Prints nothing if there are none.
			  guide            Explain how to write definitions and input values, and list the functions.

			Options:
			  --values <file>  Put the input values in this file into the cells before calculating.
			  --get <name>     Print only this sheet, cell, group or table. Can be repeated.
			                   Examples: result  'main!total'  'main!items@'  'main!rates#'
			                   Quote names with '...' because some shells treat ! specially.
			  --trace          Print which cells each value was calculated from, instead of the values.
			  --output <file>  Write the JSON to this file instead of the standard output.

			Use - as <definition> or as the --values file to read the standard input.
			Files and JSON are UTF-8.

			Exit status:
			  0  Success
			  1  Unexpected failure
			  2  Wrong usage, or a file that cannot be read or written
			  3  Problems in the definition, the input values or the names given to --get
			  4  Calculated, but the printed cells contain error values (calc only)

			Run 'psheet guide' to learn how to write definitions.
			""";

	/**
	 * 読み取った引数
	 * @param values 入力値のファイル。なければ null
	 * @param output 出力先のファイル。なければ null
	 */
	private record Options(boolean calc, String definition, String values, List<String> names, boolean trace, String output) {
	}

	/**
	 * コマンドを終わらせる誤り。説明は1行ずつ標準エラーに出す
	 */
	private static final class Failure extends Exception {

		private static final long serialVersionUID = 1L;

		private final int _status;

		Failure(int status, String message) {
			super(message);
			this._status = status;
		}
	}

	private final InputStream _in;
	private final PrintStream _out;
	private final PrintStream _err;

	private PsheetCommand(InputStream in, PrintStream out, PrintStream err) {
		this._in = in;
		this._out = out;
		this._err = err;
	}

	/**
	 * コマンドを実行します。
	 * @param args コマンドの引数
	 * @param in 標準入力
	 * @param out 標準出力。誤りがあれば何も書かない
	 * @param err 標準エラー
	 * @return 終了コード
	 */
	public static int run(List<String> args, InputStream in, PrintStream out, PrintStream err) {
		try {
			return new PsheetCommand(in, out, err).run(args);
		} catch (Failure e) {
			// 改行は、どの環境でも \n にする
			err.print(e.getMessage() + "\n");
			return e._status;
		}
	}

	private int run(List<String> args) throws Failure {
		if (args.contains("--help")) {
			print(HELP);
			return OK;
		}
		if (args.equals(List.of("--version"))) {
			// jar のマニフェストから読む。jar になっていなければ分からない
			String version = PsheetCommand.class.getPackage().getImplementationVersion();
			print("Picosheet " + (version == null ? "(unknown version)" : version) + "\n");
			return OK;
		}
		if (!args.isEmpty() && args.get(0).equals("guide")) {
			if (args.size() > 1) {
				throw usage("guide takes no arguments: " + args.get(1));
			}
			print(guide());
			return OK;
		}
		Options options = parse(args);
		checkOutput(options);
		Book book = load(options);
		if (!options.calc()) {
			warnCircularReferences(book, options.definition());
			return OK;
		}
		List<String> names = options.names();
		if (names.isEmpty()) {
			names = book.getSheets().stream().map(Sheet::getName).sorted().toList();
		}
		String json;
		try {
			json = options.trace() ? new JsonWriter().writeTrace(book, names) : new JsonWriter().write(book, names);
		} catch (ReferenceNotFoundException e) {
			throw new Failure(INPUT_ERROR, "psheet: " + e.getMessage().replace("\n", "\npsheet: "));
		}
		write(json + "\n", options.output());
		boolean hasError = names.stream().flatMap(name -> cells(book, name).stream())
				.anyMatch(cell -> cell.getValue() instanceof Value.Error);
		return hasError ? ERROR_VALUE : OK;
	}

	/**
	 * 定義の書き方の説明を、jar の中のファイルから読みます。
	 */
	private static String guide() {
		try (InputStream in = PsheetCommand.class.getResourceAsStream("guide.txt")) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static Options parse(List<String> args) throws Failure {
		if (args.isEmpty()) {
			throw usage("no command");
		}
		String command = args.get(0);
		boolean calc = command.equals("calc");
		if (!calc && !command.equals("check")) {
			throw usage("unknown command: " + command);
		}
		String definition = null;
		String values = null;
		String output = null;
		boolean trace = false;
		List<String> names = new ArrayList<>();
		for (int i = 1; i < args.size(); i++) {
			String arg = args.get(i);
			if (arg.equals("--values")) {
				values = onlyOnce(arg, values, valueOf(args, ++i));
			} else if (calc && arg.equals("--get")) {
				names.add(valueOf(args, ++i));
			} else if (calc && arg.equals("--trace")) {
				trace = true;
			} else if (calc && arg.equals("--output")) {
				output = onlyOnce(arg, output, valueOf(args, ++i));
			} else if (arg.startsWith("-") && !arg.equals(STDIN)) {
				throw usage("unknown option for " + command + ": " + arg);
			} else if (definition != null) {
				throw usage("more than one definition: " + arg);
			} else {
				definition = arg;
			}
		}
		if (definition == null) {
			throw usage("no definition");
		}
		if (STDIN.equals(output)) {
			throw usage("--output needs a file name");
		}
		if (definition.equals(STDIN) && STDIN.equals(values)) {
			throw usage("only one of the definition and --values can be -");
		}
		return new Options(calc, definition, values, names, trace, output);
	}

	private static String valueOf(List<String> args, int index) throws Failure {
		// 次の指定を値として読むと、書き忘れに気づけない
		if (index >= args.size() || args.get(index).startsWith("--")) {
			throw usage(args.get(index - 1) + " needs a value");
		}
		return args.get(index);
	}

	private static String onlyOnce(String option, String previous, String value) throws Failure {
		if (previous != null) {
			throw usage(option + " can be given only once");
		}
		return value;
	}

	private static Failure usage(String message) {
		return new Failure(USAGE_ERROR, "psheet: " + message + "\n" + USAGE.stripTrailing());
	}

	/**
	 * 出力先が、読むファイルと同じでないことを確かめます。指定の順を間違えて、定義を JSON で上書きしないためです。
	 */
	private static void checkOutput(Options options) throws Failure {
		if (options.output() == null) {
			return;
		}
		Path output = path(options.output());
		for (String input : new String[] { options.definition(), options.values() }) {
			if (input == null || input.equals(STDIN)) {
				continue;
			}
			try {
				if (Files.isSameFile(output, path(input))) {
					throw new Failure(USAGE_ERROR, "psheet: --output would overwrite " + input);
				}
			} catch (IOException e) {
				// どちらかがない。入力がないことは、読むときに知らせる
			}
		}
	}

	private Book load(Options options) throws Failure {
		String file = options.definition();
		try {
			Book book = new TextReader().read(read(file));
			if (options.values() != null) {
				file = options.values();
				new TextReader().readValues(book, read(file));
			}
			return book;
		} catch (TextReadException e) {
			String name = displayName(file);
			throw new Failure(INPUT_ERROR, String.join("\n", e.getProblems().stream()
					.map(problem -> name + ":" + problem.line() + ":" + problem.column() + ": " + problem.message()).toList()));
		} catch (LimitExceededException e) {
			throw new Failure(INPUT_ERROR, displayName(file) + ": " + e.getMessage());
		}
	}

	/**
	 * ファイルか標準入力を、UTF-8 の文字列として読みます。
	 */
	private String read(String file) throws Failure {
		try {
			byte[] bytes = file.equals(STDIN) ? _in.readAllBytes() : Files.readAllBytes(path(file));
			// 正しくないバイトを別の文字に置き換えずに、例外にする
			return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
		} catch (CharacterCodingException e) {
			throw new Failure(INPUT_ERROR, displayName(file) + ": not valid UTF-8");
		} catch (IOException e) {
			throw new Failure(USAGE_ERROR, "psheet: cannot read " + displayName(file) + ": " + reason(e));
		}
	}

	private void write(String json, String output) throws Failure {
		if (output == null) {
			print(json);
			return;
		}
		try {
			Files.writeString(path(output), json);
		} catch (IOException e) {
			throw new Failure(USAGE_ERROR, "psheet: cannot write " + output + ": " + reason(e));
		}
	}

	private void print(String text) throws Failure {
		_out.print(text);
		// PrintStream は例外を投げないので、書けたかどうかを確かめる
		if (_out.checkError()) {
			throw new Failure(USAGE_ERROR, "psheet: cannot write to the standard output");
		}
	}

	private void warnCircularReferences(Book book, String definition) {
		for (Cell cell : book.getErrorOriginCells()) {
			if (cell.getValue() instanceof Value.Error error && error.kind() == Value.ErrorKind.CIRCULAR_REFERENCE) {
				_err.print(displayName(definition) + ": warning: " + cell.getFullyQualifiedName() + ": " + error.message() + "\n");
			}
		}
	}

	/**
	 * 名前が指すもののセルを返します。名前は JsonWriter が確かめたもので、必ずあります。
	 */
	private static Collection<Cell> cells(Book book, String name) {
		int separator = name.indexOf('!');
		if (separator < 0) {
			return book.getSheet(name).getCells();
		}
		Sheet sheet = book.getSheet(name.substring(0, separator));
		String shortName = name.substring(separator + 1);
		if (sheet.groupExists(shortName)) {
			return sheet.getGroup(shortName).getCells();
		} else if (sheet.tableExists(shortName)) {
			return sheet.getTable(shortName).getCells();
		}
		return List.of(sheet.getCell(shortName));
	}

	private static Path path(String file) throws Failure {
		try {
			return Path.of(file);
		} catch (InvalidPathException e) {
			throw new Failure(USAGE_ERROR, "psheet: invalid file name: " + file);
		}
	}

	private static String displayName(String file) {
		return file.equals(STDIN) ? "<stdin>" : file;
	}

	private static String reason(IOException e) {
		// この例外の説明は、ファイル名だけになっている
		return e instanceof NoSuchFileException ? "no such file or folder" : e.toString();
	}

}
