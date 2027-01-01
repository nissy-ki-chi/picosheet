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
package com.nissy_ki_chi.picosheet.io;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.BookLimits;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.FunctionRegistry;
import com.nissy_ki_chi.picosheet.Group;
import com.nissy_ki_chi.picosheet.InvalidValuesException;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.TableCell;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.internal.Expr;
import com.nissy_ki_chi.picosheet.internal.Formula;
import com.nissy_ki_chi.picosheet.internal.FormulaParser;
import com.nissy_ki_chi.picosheet.internal.InputAccess;
import com.nissy_ki_chi.picosheet.internal.Limits;
import com.nissy_ki_chi.picosheet.internal.RelativeAddress;
import com.nissy_ki_chi.picosheet.internal.TableInput;
import com.nissy_ki_chi.picosheet.io.TextReadException.Problem;

/**
 * テキスト形式(<code>.psheet</code>)の定義を読み込んで、新しいブックを作ります(DESIGN.md 5)。
 * <pre>
 * sheet main [precision = 10, rounding = HALF_UP]
 *
 * price = 1,200                [label = "単価"]
 * qty   = 3
 * total = price * qty
 *       + shipping             # 行頭が演算子なので、前の行の続き
 * shipping = 500               # 書く順番は自由
 * items@ = price, total
 * rates# =
 *   | 0.08 | "食品"   |
 *   | 0.10 | "その他" |
 * </pre>
 * 値として書く数値には、見やすさのためのカンマを、数字の間のどこにでも入れられます。式の中では使えません。<br>
 * 読み込み済みのブックに、同じ書き方で入力値だけを入れることもできます({@link #readValues(Book, String)})。<br>
 * 誤りは、行と桁を付けてまとめて {@link TextReadException} で知らせます。
 */
public class TextReader {

	/**
	 * <code>sheet</code> の見出しより前に書いたセルを入れるシートの名前
	 */
	private static final String DEFAULT_SHEET_NAME = "Sheet1";

	/**
	 * <code>book</code> の見出しがないときのブックの名前
	 */
	private static final String DEFAULT_BOOK_NAME = "Book1";

	private final FunctionRegistry _functions;

	private BookLimits _limits = BookLimits.DEFAULT;

	private boolean _formulaErrorsKept = false;

	/**
	 * 組み込みの関数だけを使えるブックを作るオブジェクトを作成します。
	 */
	public TextReader() {
		this(FunctionRegistry.withBuiltins());
	}

	/**
	 * 使える関数を指定して、オブジェクトを作成します。
	 * @param functions 関数の一覧。作ったブックには、読み込むときの一覧の写しを持たせます
	 */
	public TextReader(FunctionRegistry functions) {
		this._functions = functions;
	}

	/**
	 * 作るブックの、メモリと時間の上限を指定します(DESIGN.md 3.28)。既定は {@link BookLimits#DEFAULT} です。<br>
	 * 超えると、読み込みは {@link com.nissy_ki_chi.picosheet.LimitExceededException} になります。<br>
	 * {@link #readValues(Book, String)} では、渡したブックの上限を使います。
	 * @param limits 上限
	 * @return このオブジェクトへの参照
	 */
	public TextReader limits(BookLimits limits) {
		this._limits = Objects.requireNonNull(limits, "Limits cannot be null");
		return this;
	}

	/**
	 * 式の誤り(読めない式、ない名前の参照、登録されていない関数)があっても、例外にせずエラー値としてセルに残すかを指定します。<br>
	 * 既定では残さず、例外にします。
	 * @param kept エラー値として残す場合 true
	 * @return このオブジェクトへの参照
	 */
	public TextReader keepFormulaErrors(boolean kept) {
		this._formulaErrorsKept = kept;
		return this;
	}

	/**
	 * 定義を読み込みます。
	 * @param text 定義の文字列
	 * @return 新しいブック
	 * @throws TextReadException 定義に誤りがある場合
	 */
	public Book read(String text) throws TextReadException {
		try {
			return read(new StringReader(text));
		} catch (IOException e) {
			// StringReader では起きない
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * 定義を読み込みます。渡された Reader は閉じません。
	 * @param reader 定義のテキスト。ファイルは UTF-8 で開いてください
	 * @return 新しいブック
	 * @throws IOException 読み込みに失敗した場合
	 * @throws TextReadException 定義に誤りがある場合
	 */
	public Book read(Reader reader) throws IOException, TextReadException {
		return new Loader(_formulaErrorsKept).load(buffered(reader));
	}

	/**
	 * すでにあるセルに、入力値だけをまとめて入れて、1回だけ再計算します(DESIGN.md 5.10)。
	 * <pre>
	 * sheet main
	 * price = 1500
	 * discount =                   # 空にする
	 * rates#R2C1 = 0.12
	 * </pre>
	 * テーブルの値は、<code>items# =</code> か <code>items#R1C1:RxC7 =</code> の後に、定義と同じ形の行で丸ごと書けます。
	 * 行が足りなければ、最後の行の式を写しながら末尾に足します。書いた行のほうが少なければ、残りの行の値を空にします。<br>
	 * 書けるのは、値と <code>sheet</code> の見出しだけです。見出しより前に書いた値は <code>Sheet1</code> のセルに入れます。
	 * 書かなかったセルは、前の値のままです。<br>
	 * 値を入れる決まりは {@link Book#setValues(java.util.Map)} と同じです。式の入ったセルには入れられません。<br>
	 * 誤りが1つでもあれば例外を投げ、ブックは何も変えません。{@link #keepFormulaErrors(boolean)} の指定は影響しません。
	 * @param book 値を入れるブック
	 * @param text 入力値の文字列
	 * @throws TextReadException 入力値に誤りがある場合
	 */
	public void readValues(Book book, String text) throws TextReadException {
		try {
			readValues(book, new StringReader(text));
		} catch (IOException e) {
			// StringReader では起きない
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * すでにあるセルに、入力値だけをまとめて入れて、1回だけ再計算します。渡された Reader は閉じません。<br>
	 * 書き方と決まりは {@link #readValues(Book, String)} と同じです。
	 * @param book 値を入れるブック
	 * @param reader 入力値のテキスト。ファイルは UTF-8 で開いてください
	 * @throws IOException 読み込みに失敗した場合。ブックは何も変えません
	 * @throws TextReadException 入力値に誤りがある場合
	 */
	public void readValues(Book book, Reader reader) throws IOException, TextReadException {
		new ValuesLoader(book).loadValues(buffered(reader));
	}

	private static BufferedReader buffered(Reader reader) {
		return reader instanceof BufferedReader br ? br : new BufferedReader(reader);
	}

	/**
	 * 値として入れるものなら、その値を返します。式なら null を返します(DESIGN.md 5.5)。
	 * 後ろに % が1つ付いた数値も値です(8% は 0.08)。<br>
	 * 括弧は木に残らないので、(5) を値にしないように、位置も確かめます。
	 * @param source 前後の空白を除いた、値か式の文字列
	 * @param formula source を解析したもの
	 */
	static Value literalOf(String source, Formula formula) {
		if (!(formula instanceof Formula.Parsed parsed)) {
			return null;
		}
		// #REF! は値として入れられないので、式にする
		if (parsed.expr() instanceof Expr.Literal literal && literal.position() == 0 && !(literal.value() instanceof Value.Error)) {
			return literal.value();
		}
		if (source.indexOf('(') >= 0) {
			return null;
		}
		boolean percent = parsed.expr() instanceof Expr.Unary unary && unary.operatorType() == Expr.Unary.UnaryOperatorType.PERCENT;
		BigDecimal number = signedNumberOf(percent ? ((Expr.Unary) parsed.expr()).operand() : parsed.expr());
		if (number == null) {
			return null;
		}
		return new Value.Numeric(percent ? number.movePointLeft(2) : number);
	}

	/**
	 * 数値か、- の付いた数値なら、その値を返します。それ以外は null を返します。
	 */
	private static BigDecimal signedNumberOf(Expr expr) {
		if (expr instanceof Expr.Literal literal && literal.value() instanceof Value.Numeric numeric) {
			return numeric.value();
		}
		if (expr instanceof Expr.Unary unary && unary.operatorType() == Expr.Unary.UnaryOperatorType.NEGATE
				&& unary.operand() instanceof Expr.Literal literal && literal.value() instanceof Value.Numeric numeric) {
			return numeric.value().negate();
		}
		return null;
	}

	/**
	 * 数字と小数点とカンマだけでできた文字列。負の数の - と、後ろの % は付いてもよい
	 */
	private static final Pattern NUMBER_CHARACTERS = Pattern.compile("-?\\s*[0-9.,]+\\s*%?");

	/**
	 * カンマのない数値。負の数の - と、後ろの % は付いてもよい
	 */
	private static final Pattern NUMBER = Pattern.compile("-?\\s*(?:[0-9]+\\.?[0-9]*|\\.[0-9]+)\\s*%?");

	/**
	 * 数字と数字の間にないカンマ
	 */
	private static final Pattern MISPLACED_COMMA = Pattern.compile("(?<![0-9]),|,(?![0-9])");

	/**
	 * 数値1つだけの文字列から、見やすさのためのカンマを除きます(DESIGN.md 5.5)。<br>
	 * 数値でないものと、カンマの位置に誤りがあるものは、渡されたまま返します。
	 * @param source 前後の空白を除いた、値か式の文字列
	 */
	private static String removeCommas(String source) {
		if (source.indexOf(',') < 0 || !NUMBER_CHARACTERS.matcher(source).matches() || MISPLACED_COMMA.matcher(source).find()) {
			return source;
		}
		String number = source.replace(",", "");
		return NUMBER.matcher(number).matches() ? number : source;
	}

	/**
	 * 文の始まりの名前。@ か # か #R1C1 か #R1C1:RxC2 が付くこともある
	 */
	private static final Pattern NAME = Pattern.compile(
			"([a-zA-Z_][a-zA-Z0-9_]*)(@|#(?:R[0-9]+C[0-9]+(?::R(?:[0-9]+|x)C(?:[0-9]+|x))?)?)?");

	/**
	 * 入力ファイルで、テーブルを丸ごと書くときの範囲
	 */
	private static final Pattern INPUT_RANGE = Pattern.compile("#(?:R1C([0-9]{1,9}):RxC([0-9]{1,9}|x))?");

	/**
	 * 相対参照の、行の差の部分
	 */
	private static final Pattern OFFSET = Pattern.compile("R\\[[+-]?[0-9]+\\]");

	/**
	 * グループに入れるセルの名前。別のシートのセルとテーブルの中のセルも読む
	 */
	private static final Pattern MEMBER = Pattern.compile(
			"(?:([a-zA-Z_][a-zA-Z0-9_]*)!)?[a-zA-Z_][a-zA-Z0-9_]*(?:#R[0-9]+C[0-9]+)?");

	/**
	 * 属性の値。文字列か数値か名前
	 */
	private static final Pattern ATTRIBUTE_VALUE = Pattern.compile(
			"\"[^\"]*+(?:\"\"[^\"]*+)*+\"|-?[0-9]+(?:\\.[0-9]+)?|[a-zA-Z_][a-zA-Z0-9_]*");

	/**
	 * 文の中の位置。誤りを知らせるために持ち歩く
	 */
	private record Place(TextStatement statement, int offset) {

		Place plus(int length) {
			return new Place(statement, offset + length);
		}
	}

	/**
	 * 属性の値。text は書いてあるとおりの文字列
	 */
	private record AttributeValue(String text, Place place) {

		boolean isString() {
			return text.startsWith("\"");
		}

		String string() {
			return text.substring(1, text.length() - 1).replace("\"\"", "\"");
		}
	}

	/**
	 * セルに入れる値か式。formula が null なら空
	 */
	private record Content(String source, Formula formula, Place place) {
	}

	private record CellDefinition(String name, Content content, String label, Place place) {
	}

	private record Member(String name, Place place) {
	}

	private record GroupDefinition(String name, List<Member> members, String label) {
	}

	private record TableDefinition(String name, List<List<Content>> rows, String label) {
	}

	private static final class SheetDefinition {
		final String _name;
		String _label = "";
		MathContext _mathContext = Sheet.DEFAULT_MATH_CONTEXT;
		final List<CellDefinition> _cells = new ArrayList<>();
		final List<CellDefinition> _tableCells = new ArrayList<>();
		final List<GroupDefinition> _groups = new ArrayList<>();
		final List<TableDefinition> _tables = new ArrayList<>();
		/**
		 * もう定義した名前(@ や #R1C1 も含む)
		 */
		final Set<String> _names = new HashSet<>();

		SheetDefinition(String name) {
			this._name = name;
		}
	}

	/**
	 * 1つの文の誤りを見つけたときに、その文を読むのをやめるための例外です。クラスの外には出しません。
	 */
	private static final class StatementException extends Exception {
		private static final long serialVersionUID = 1L;
		final transient Problem _problem;

		StatementException(Place place, String message) {
			super(message, null, false, false);
			this._problem = place.statement().problem(place.offset(), message);
		}
	}

	/**
	 * 定義の1回の読み込みです。
	 */
	private class Loader {

		/**
		 * 式の誤りを、エラー値としてセルに残すか
		 */
		private final boolean _errorsKept;
		private final List<Problem> _problems = new ArrayList<>();
		private final Map<String, SheetDefinition> _sheets = new LinkedHashMap<>();
		private String _bookName = DEFAULT_BOOK_NAME;
		private String _bookLabel = "";
		/**
		 * いま読んでいるシート。sheet の見出しも名前もまだなければ null
		 */
		private SheetDefinition _currentSheet = null;

		Loader(boolean errorsKept) {
			this._errorsKept = errorsKept;
		}

		/**
		 * 文に分けて読みます。形式の誤りがあれば、すべて集めて例外にします。
		 */
		final void readStatements(BufferedReader reader) throws IOException, TextReadException {
			List<TextStatement> statements = TextStatement.split(reader, _problems);
			for (int i = 0; i < statements.size(); i++) {
				try {
					readStatement(statements.get(i), i == 0);
				} catch (StatementException e) {
					_problems.add(e._problem);
				}
			}
			throwIfProblems();
		}

		Book load(BufferedReader reader) throws IOException, TextReadException {
			// 1. 文を読み、形式の誤りを集める
			readStatements(reader);

			// 2. 名前のあるものをすべて作る。式はまだ入れないので、書く順番は自由
			Book book = new Book(_bookName, _functions, _limits).setLabel(_bookLabel);
			book.recalcDisable();
			Map<Cell, Content> contents = createAll(book);
			throwIfProblems();

			// 3. 値と式を入れて、最後に1回だけ計算する
			contents.forEach(this::setContent);
			book.recalcEnable();
			return book;
		}

		final void throwIfProblems() throws TextReadException {
			if (!_problems.isEmpty()) {
				_problems.sort(Comparator.comparingInt(Problem::line).thenComparingInt(Problem::column));
				throw new TextReadException(_problems);
			}
		}

		final void addProblem(Place place, String message) {
			_problems.add(place.statement().problem(place.offset(), message));
		}

		// ---- 文を読む ----

		private void readStatement(TextStatement statement, boolean first) throws StatementException {
			String text = statement.text();
			Place start = new Place(statement, 0);
			Matcher name = NAME.matcher(text);
			if (!name.lookingAt()) {
				throw new StatementException(start, "Expected a name but found '" + text.charAt(0) + "'");
			}
			int next = TextStatement.skipSpaces(text, name.end());
			if (next < text.length() && text.charAt(next) == '=') {
				readDefinition(statement, name.group(1), name.group(2), next + 1);
			} else if (name.group().equals("book")) {
				readBook(statement, next, first);
			} else if (name.group().equals("sheet")) {
				readSheet(statement, next);
			} else if (next < text.length() && text.charAt(next) == '!') {
				throw new StatementException(start,
						"Cannot define a cell of another sheet here; write it under 'sheet " + name.group() + "'");
			} else {
				throw new StatementException(new Place(statement, next), "Expected '=' after '" + name.group() + "'");
			}
		}

		void readBook(TextStatement statement, int offset, boolean first) throws StatementException {
			if (!first) {
				throw new StatementException(new Place(statement, 0), "'book' must be the first statement");
			}
			int end = readHeadingName(statement, offset, "book");
			_bookName = statement.text().substring(offset, end);
			Map<String, AttributeValue> attributes = readHeadingAttributes(statement, end, "book", Set.of("uses", "label"));
			_bookLabel = label(attributes);
			AttributeValue uses = attributes.get("uses");
			if (uses != null) {
				for (String function : string("uses", uses).split(",", -1)) {
					String functionName = function.strip();
					if (functionName.isEmpty()) {
						addProblem(uses.place(), "'uses' must be function names separated by ','");
					} else if (!_functions.contains(functionName)) {
						addProblem(uses.place(), "Function '" + functionName + "' is not registered");
					}
				}
			}
		}

		void readSheet(TextStatement statement, int offset) throws StatementException {
			int end = readHeadingName(statement, offset, "sheet");
			String name = statement.text().substring(offset, end);
			// 属性に誤りがあっても、続くセルは新しいシートに入れる
			SheetDefinition sheet = new SheetDefinition(name);
			_currentSheet = sheet;
			if (_sheets.putIfAbsent(name, sheet) != null) {
				throw new StatementException(new Place(statement, offset), "Sheet '" + name + "' is already defined");
			}
			Map<String, AttributeValue> attributes =
					readHeadingAttributes(statement, end, "sheet", Set.of("precision", "rounding", "label"));
			sheet._label = label(attributes);
			int precision = Sheet.DEFAULT_MATH_CONTEXT.getPrecision();
			RoundingMode rounding = Sheet.DEFAULT_MATH_CONTEXT.getRoundingMode();
			if (attributes.get("precision") instanceof AttributeValue value) {
				precision = precision(value);
			}
			if (attributes.get("rounding") instanceof AttributeValue value) {
				rounding = rounding(value);
			}
			sheet._mathContext = new MathContext(precision, rounding);
		}

		/**
		 * 見出しの名前を読み、名前の終わりの位置を返します。
		 */
		final int readHeadingName(TextStatement statement, int offset, String heading) throws StatementException {
			Matcher name = NAME.matcher(statement.text());
			name.region(offset, statement.text().length());
			if (!name.lookingAt() || name.group(2) != null) {
				throw new StatementException(new Place(statement, offset), "Expected a " + heading + " name after '" + heading + "'");
			}
			return name.end();
		}

		private Map<String, AttributeValue> readHeadingAttributes(TextStatement statement, int offset, String target,
				Set<String> allowed) throws StatementException {
			int next = TextStatement.skipSpaces(statement.text(), offset);
			if (next < statement.text().length() && statement.text().charAt(next) != '[') {
				throw unexpected(statement, next);
			}
			return readAttributes(statement, next, target, allowed);
		}

		/**
		 * セル・グループ・テーブル・テーブルの中のセルの定義を読みます。
		 * @param suffix 名前に付いた @ か # か #R1C1。なければ null
		 * @param offset = のすぐ後ろの位置
		 */
		void readDefinition(TextStatement statement, String baseName, String suffix, int offset) throws StatementException {
			Place start = new Place(statement, 0);
			if (_currentSheet == null) {
				_currentSheet = new SheetDefinition(DEFAULT_SHEET_NAME);
				_sheets.put(DEFAULT_SHEET_NAME, _currentSheet);
			}
			String name = suffix == null ? baseName : baseName + suffix;
			if (suffix == null && (name.equalsIgnoreCase("TRUE") || name.equalsIgnoreCase("FALSE"))) {
				throw new StatementException(start, "'" + name + "' cannot be used as a cell name");
			}
			checkTableAddress(suffix, start);
			if (suffix != null && suffix.indexOf(':') >= 0) {
				throw new StatementException(start, "A table range can only be written in input values");
			}
			if (!_currentSheet._names.add(name)) {
				throw new StatementException(start, "'" + name + "' is already defined");
			}

			int bodyEnd = findAttributes(statement.text(), offset);
			boolean labelAllowed = suffix == null || suffix.length() == 1;
			String target = suffix == null ? "cell" : suffix.equals("@") ? "group" : labelAllowed ? "table" : "table cell";
			String label = label(readAttributes(statement, bodyEnd, target, labelAllowed ? Set.of("label") : Set.of()));

			switch (target) {
				case "cell" -> _currentSheet._cells.add(new CellDefinition(name, readContent(statement, offset, bodyEnd), label, start));
				case "table cell" -> _currentSheet._tableCells.add(new CellDefinition(name, readContent(statement, offset, bodyEnd), label, start));
				case "group" -> _currentSheet._groups.add(new GroupDefinition(name, readMembers(statement, offset, bodyEnd), label));
				default -> _currentSheet._tables.add(new TableDefinition(name, readRows(statement, offset, bodyEnd, 0), label));
			}
		}

		/**
		 * テーブルの中のセルの番号が、1から始まり、前に0が付いていないことを確かめます。
		 */
		final void checkTableAddress(String suffix, Place place) throws StatementException {
			if (suffix != null && (suffix.startsWith("#R0") || suffix.contains("C0"))) {
				throw new StatementException(place, "Row and column numbers start at 1, without leading zeros");
			}
		}

		/**
		 * 値か式を1つ読みます。読めない式は誤りにします(エラー値として残す場合は、そのままにします)。
		 */
		final Content readContent(TextStatement statement, int start, int end) {
			String text = statement.text();
			start = Math.min(TextStatement.skipSpaces(text, start), end);
			end = trimEnd(text, start, end);
			Place place = new Place(statement, start);
			String source = removeCommas(text.substring(start, end));
			if (source.isEmpty()) {
				return new Content(source, null, place);
			}
			Formula formula = FormulaParser.makeFormula(source);
			if (formula instanceof Formula.Invalid invalid && !_errorsKept) {
				Matcher comma = MISPLACED_COMMA.matcher(source);
				if (NUMBER_CHARACTERS.matcher(source).matches() && comma.find()) {
					addProblem(place.plus(comma.start()), "A comma in a number must be between two digits");
				} else {
					// 行と桁を付けて知らせるので、説明の中の式の位置は除く
					addProblem(place.plus(invalid.position()), invalid.message().replace(" at position " + invalid.position(), ""));
				}
			}
			if (literalOf(source, formula) instanceof Value.Numeric(BigDecimal number) && !Limits.isAllowed(number)) {
				addProblem(place, "A number can have at most " + Limits.MAX_DIGITS + " digits on each side of the decimal point");
			}
			return new Content(source, formula, place);
		}

		private List<Member> readMembers(TextStatement statement, int start, int end) throws StatementException {
			String text = statement.text();
			List<Member> members = new ArrayList<>();
			int index = TextStatement.skipSpaces(text, start);
			if (index >= end) {
				return members;
			}
			Matcher matcher = MEMBER.matcher(text);
			while (true) {
				matcher.region(index, end);
				if (!matcher.lookingAt()) {
					throw new StatementException(new Place(statement, Math.min(index, text.length())), "Expected a cell name");
				}
				Place place = new Place(statement, index);
				if (matcher.group(1) != null && !matcher.group(1).equals(_currentSheet._name)) {
					// Group は、同じシートのセルだけを持てる
					addProblem(place, "A group can only contain cells of its own sheet: '" + matcher.group() + "'");
				}
				members.add(new Member(matcher.group(), place));
				index = TextStatement.skipSpaces(text, matcher.end());
				if (index >= end) {
					return members;
				}
				if (text.charAt(index) != ',') {
					throw unexpected(statement, index);
				}
				index = TextStatement.skipSpaces(text, index + 1);
			}
		}

		/**
		 * テーブルの行を読みます。1行は | で始まり | で終わります。
		 * @param columns 列の数。0なら、1行目に合わせる
		 */
		final List<List<Content>> readRows(TextStatement statement, int start, int end, int columns) throws StatementException {
			String text = statement.text();
			List<List<Content>> rows = new ArrayList<>();
			int index = start;
			while ((index = TextStatement.skipSpaces(text, index)) < end) {
				int lineEnd = text.indexOf('\n', index);
				if (lineEnd < 0 || lineEnd > end) {
					lineEnd = end;
				}
				int rowEnd = trimEnd(text, index, lineEnd);
				if (text.charAt(index) != '|') {
					throw new StatementException(new Place(statement, index), "A table row must start with '|'");
				}
				if (rowEnd - index < 2 || text.charAt(rowEnd - 1) != '|') {
					throw new StatementException(new Place(statement, rowEnd - 1), "A table row must end with '|'");
				}
				List<Content> row = new ArrayList<>();
				int cellStart = index + 1;
				while (cellStart < rowEnd) {
					int separator = findOutsideString(text, '|', cellStart);
					row.add(readContent(statement, cellStart, separator));
					cellStart = separator + 1;
				}
				if (columns == 0) {
					columns = row.size();
				} else if (columns != row.size()) {
					throw new StatementException(new Place(statement, index),
							"Expected " + columns + " columns but found " + row.size());
				}
				rows.add(row);
				index = lineEnd;
			}
			if (rows.isEmpty()) {
				throw new StatementException(new Place(statement, 0), "A table needs at least one row");
			}
			return rows;
		}

		// ---- 属性を読む ----

		/**
		 * [名前 = 値, ...] を読みます。offset が文の終わりなら、属性はありません。
		 * @param offset [ の位置か、文の終わり
		 */
		private Map<String, AttributeValue> readAttributes(TextStatement statement, int offset, String target,
				Set<String> allowed) throws StatementException {
			String text = statement.text();
			Map<String, AttributeValue> attributes = new HashMap<>();
			if (offset >= text.length()) {
				return attributes;
			}
			int index = offset + 1;
			Matcher name = NAME.matcher(text);
			Matcher value = ATTRIBUTE_VALUE.matcher(text);
			while (true) {
				index = TextStatement.skipSpaces(text, index);
				name.region(index, text.length());
				if (!name.lookingAt() || name.group(2) != null) {
					throw new StatementException(new Place(statement, index), "Expected an attribute name");
				}
				Place namePlace = new Place(statement, index);
				index = TextStatement.skipSpaces(text, name.end());
				if (index >= text.length() || text.charAt(index) != '=') {
					throw new StatementException(new Place(statement, index), "Expected '=' after '" + name.group() + "'");
				}
				index = TextStatement.skipSpaces(text, index + 1);
				value.region(index, text.length());
				if (!value.lookingAt()) {
					throw new StatementException(new Place(statement, index), "Expected a string, a number or a name");
				}
				if (!allowed.contains(name.group())) {
					addProblem(namePlace, "Unknown attribute '" + name.group() + "' for a " + target);
				} else if (attributes.put(name.group(), new AttributeValue(value.group(), new Place(statement, index))) != null) {
					addProblem(namePlace, "Attribute '" + name.group() + "' is already specified");
				}
				index = TextStatement.skipSpaces(text, value.end());
				if (index < text.length() && text.charAt(index) == ']') {
					break;
				}
				if (index >= text.length() || text.charAt(index) != ',') {
					throw unexpected(statement, index);
				}
				index++;
			}
			index = TextStatement.skipSpaces(text, index + 1);
			if (index < text.length()) {
				throw unexpected(statement, index);
			}
			return attributes;
		}

		private String label(Map<String, AttributeValue> attributes) throws StatementException {
			AttributeValue value = attributes.get("label");
			return value == null ? "" : string("label", value);
		}

		private String string(String name, AttributeValue value) throws StatementException {
			if (!value.isString()) {
				throw new StatementException(value.place(), "'" + name + "' must be a string");
			}
			return value.string();
		}

		private int precision(AttributeValue value) throws StatementException {
			try {
				int precision = Integer.parseInt(value.text());
				if (precision > Limits.MAX_PRECISION) {
					throw new StatementException(value.place(), "'precision' must be " + Limits.MAX_PRECISION + " or less");
				}
				if (precision >= 0) {
					return precision;
				}
			} catch (NumberFormatException e) {
				// 下で誤りにする
			}
			throw new StatementException(value.place(), "'precision' must be an integer of 0 or more");
		}

		private RoundingMode rounding(AttributeValue value) throws StatementException {
			for (RoundingMode mode : RoundingMode.values()) {
				// UNNECESSARY は、丸めが要るときに例外になるので使えない
				if (mode != RoundingMode.UNNECESSARY && mode.name().equals(value.text())) {
					return mode;
				}
			}
			throw new StatementException(value.place(), "Unknown rounding mode: " + value.text());
		}

		// ---- ブックを作る ----

		/**
		 * シート・セル・テーブル・グループをすべて作り、名前の誤りを集めます。
		 * @return セルに入れるもの
		 */
		private Map<Cell, Content> createAll(Book book) {
			Map<Cell, Content> contents = new LinkedHashMap<>();
			for (SheetDefinition definition : _sheets.values()) {
				Sheet sheet = book.addSheet(definition._name).setLabel(definition._label);
				sheet.setMathContext(definition._mathContext);
				for (CellDefinition cell : definition._cells) {
					contents.put(sheet.addCell(cell.name()).setLabel(cell.label()), cell.content());
				}
				for (TableDefinition table : definition._tables) {
					createTable(sheet, table, contents);
				}
				for (CellDefinition cell : definition._tableCells) {
					Cell found = findCell(sheet, cell.name());
					if (found == null) {
						addProblem(cell.place(), "Table cell not found: " + cell.name());
					} else {
						// テーブルの行に書いた値と置き換える
						contents.put(found, cell.content());
					}
				}
				for (GroupDefinition group : definition._groups) {
					createGroup(sheet, group);
				}
			}
			if (!_errorsKept) {
				contents.forEach((cell, content) -> checkNames(book, cell, content));
			}
			return contents;
		}

		private void createTable(Sheet sheet, TableDefinition definition, Map<Cell, Content> contents) {
			List<List<Content>> rows = definition.rows();
			Table table = sheet.addTable(definition.name(), rows.size(), rows.get(0).size()).setLabel(definition.label());
			for (int row = 0; row < rows.size(); row++) {
				for (int column = 0; column < rows.get(row).size(); column++) {
					contents.put(table.getCell(row + 1, column + 1), rows.get(row).get(column));
				}
			}
		}

		private void createGroup(Sheet sheet, GroupDefinition definition) {
			Group group = sheet.addGroup(definition.name()).setLabel(definition.label());
			for (Member member : definition.members()) {
				Cell cell = findCell(sheet, member.name());
				if (cell == null) {
					addProblem(member.place(), "Cell not found: " + member.name());
				} else {
					group.addCell(cell);
				}
			}
		}

		/**
		 * 式の中の、ない名前の参照と、登録されていない関数を誤りにします。<br>
		 * IF の使わない側のように、計算では読まない部分も確かめます。
		 */
		private void checkNames(Book book, Cell cell, Content content) {
			if (!(content.formula() instanceof Formula.Parsed parsed)) {
				return;
			}
			for (Expr reference : parsed.references()) {
				String name = Formula.nameOf(reference);
				if (!(cell instanceof TableCell) && RelativeAddress.needsTable(name)) {
					addProblem(content.place().plus(reference.position()), "'" + name + "' can only be used in a table cell");
				} else if (!exists(book, cell, name, reference)) {
					addProblem(content.place().plus(reference.position()), "Reference not found: " + name);
				}
			}
			checkFunctions(parsed.expr(), content.place());
		}

		private void checkFunctions(Expr expr, Place place) {
			switch (expr) {
				case Expr.Function function -> {
					if (!_functions.contains(function.functionName())) {
						addProblem(place.plus(function.position()), "Function '" + function.functionName() + "' is not registered");
					}
					function.arguments().forEach(argument -> checkFunctions(argument, place));
				}
				case Expr.Unary unary -> checkFunctions(unary.operand(), place);
				case Expr.Binary binary -> {
					checkFunctions(binary.leftOperand(), place);
					checkFunctions(binary.rightOperand(), place);
				}
				case Expr.Literal e -> { }
				case Expr.Reference e -> { }
				case Expr.GroupReference e -> { }
				case Expr.TableReference e -> { }
			}
		}

		/**
		 * 式の中の名前が指すものがあるかを返します。名前の決まりは、計算するときと同じです。
		 */
		private boolean exists(Book book, Cell cell, String name, Expr reference) {
			Sheet sheet = cell.getSheet();
			if (cell instanceof TableCell) {
				String cellName = cell.getName();
				name = RelativeAddress.toAbsolute(name, Integer.parseInt(cellName.substring(cellName.indexOf('#') + 2, cellName.lastIndexOf('C'))));
			}
			int separator = name.indexOf('!');
			if (separator >= 0) {
				if (!book.sheetExists(name.substring(0, separator))) {
					return false;
				}
				sheet = book.getSheet(name.substring(0, separator));
				name = name.substring(separator + 1);
			} else if (cell instanceof TableCell && RelativeAddress.isBareAddress(name)) {
				// テーブルの中のセルの式では、R1C1 や R1C1:R2C1 はそのテーブルを指す
				name = cell.getName().substring(0, cell.getName().indexOf('#') + 1) + name;
			}
			if (reference instanceof Expr.Reference) {
				return findCell(sheet, name) != null;
			}
			if (reference instanceof Expr.GroupReference) {
				return sheet.groupExists(name);
			}
			int sharp = name.indexOf('#') + 1;
			if (!sheet.tableExists(name.substring(0, sharp))) {
				return false;
			}
			if (sharp == name.length()) {
				return true;
			}
			try {
				sheet.getTable(name.substring(0, sharp)).getRange(name.substring(sharp)).getCells();
				return true;
			} catch (IllegalArgumentException e) {
				// 範囲がテーブルの外
				return false;
			}
		}

		/**
		 * セルを探します。なければ null を返します。
		 */
		private Cell findCell(Sheet sheet, String name) {
			try {
				return sheet.getCell(name);
			} catch (ReferenceNotFoundException | IllegalArgumentException e) {
				return null;
			}
		}

		/**
		 * セルに値か式を入れます。リテラル1つと、- や % の付いた数値は値、それ以外は式です(DESIGN.md 5.5)。
		 */
		private void setContent(Cell cell, Content content) {
			if (content.formula() == null) {
				cell.setEmptyValue();
				return;
			}
			Value value = literalOf(content.source(), content.formula());
			if (value instanceof Value.Numeric numeric) {
				cell.setNumberValue(numeric.value());
			} else if (value instanceof Value.Text text) {
				cell.setTextValue(text.value());
			} else if (value instanceof Value.Bool bool) {
				cell.setBooleanValue(bool.value());
			} else if (value instanceof Value.DateTime dateTime) {
				cell.setDateTimeValue(dateTime.value());
			} else {
				// 先頭の = は取り除かれるので、必ず付けて渡す
				cell.setFormula("=" + content.source());
			}
		}

		// ---- 文字列を調べる ----

		private StatementException unexpected(TextStatement statement, int offset) {
			String text = statement.text();
			return new StatementException(new Place(statement, offset),
					offset < text.length() ? "Unexpected '" + text.charAt(offset) + "'" : "Unexpected end of statement");
		}

		/**
		 * 文字列リテラルの外にある文字を探します。なければ、文の終わりの位置を返します。
		 */
		final int findOutsideString(String text, char target, int start) {
			boolean quoted = false;
			for (int i = start; i < text.length(); i++) {
				char c = text.charAt(i);
				if (c == '"') {
					quoted = !quoted;
				} else if (c == target && !quoted) {
					return i;
				}
			}
			return text.length();
		}

		/**
		 * 属性の始まりの [ を探します。なければ、文の終わりの位置を返します。<br>
		 * 相対参照の [ (R[-1]C3)は、R のすぐ後ろにあり、中が符号か数字なので見分けられます。
		 */
		final int findAttributes(String text, int start) {
			int index = findOutsideString(text, '[', start);
			while (index < text.length() && OFFSET.matcher(text).region(Math.max(start, index - 1), text.length()).lookingAt()) {
				index = findOutsideString(text, '[', index + 1);
			}
			return index;
		}

		private int trimEnd(String text, int start, int end) {
			while (end > start && TextStatement.isSpace(text.charAt(end - 1))) {
				end--;
			}
			return end;
		}

	}

	/**
	 * 入力値だけの1回の読み込みです(DESIGN.md 5.10)。文の分け方と値の見分け方は、定義と同じです。
	 */
	private final class ValuesLoader extends Loader {

		private final Book _book;
		/**
		 * いま読んでいるシートの名前。sheet の見出しも値もまだなければ null
		 */
		private String _sheetName = null;
		private final Set<String> _sheetNames = new HashSet<>();
		/**
		 * 完全な名前(シート名!セル名)ごとの値と、その名前を書いた位置
		 */
		private final Map<String, Value> _values = new LinkedHashMap<>();
		private final Map<String, Place> _places = new HashMap<>();
		/**
		 * 丸ごと書いたテーブル
		 */
		private final List<TableInput> _tables = new ArrayList<>();
		/**
		 * 1セルずつ書いた、テーブルの中のセルの名前。「シート名!テーブル名#C列」ごと
		 */
		private final Map<String, String> _cellsInColumn = new HashMap<>();

		ValuesLoader(Book book) {
			super(false);
			this._book = book;
		}

		void loadValues(BufferedReader reader) throws IOException, TextReadException {
			// 1. 文を読み、形式の誤りとないシートを集める
			readStatements(reader);

			// 2. まとめて入れる。ないセルなどの誤りは、書いた位置に直す
			try {
				InputAccess.setter().set(_book, _values, _tables);
			} catch (InvalidValuesException e) {
				for (InvalidValuesException.Problem problem : e.getProblems()) {
					addProblem(_places.get(problem.name()), problem.toString());
				}
				throwIfProblems();
			}
		}

		@Override
		void readBook(TextStatement statement, int offset, boolean first) throws StatementException {
			throw new StatementException(new Place(statement, 0), "'book' cannot be written in input values");
		}

		@Override
		void readSheet(TextStatement statement, int offset) throws StatementException {
			int end = readHeadingName(statement, offset, "sheet");
			selectSheet(statement.text().substring(offset, end), new Place(statement, offset));
			int next = TextStatement.skipSpaces(statement.text(), end);
			if (next < statement.text().length()) {
				throw new StatementException(new Place(statement, next), "Expected only a sheet name after 'sheet'");
			}
		}

		/**
		 * 続く値を入れるシートを選びます。誤りがあっても、続く文の形式は調べます。
		 */
		private void selectSheet(String name, Place place) {
			_sheetName = name;
			if (!_sheetNames.add(name)) {
				addProblem(place, "Sheet '" + name + "' is already specified");
			} else if (!_book.sheetExists(name)) {
				addProblem(place, "Sheet not found: " + name);
			}
		}

		@Override
		void readDefinition(TextStatement statement, String baseName, String suffix, int offset) throws StatementException {
			Place start = new Place(statement, 0);
			if (_sheetName == null) {
				selectSheet(DEFAULT_SHEET_NAME, start);
			}
			if (suffix != null && suffix.equals("@")) {
				throw new StatementException(start, "A group cannot be written in input values");
			}
			checkTableAddress(suffix, start);
			if (suffix != null && (suffix.length() == 1 || suffix.indexOf(':') >= 0)) {
				readTable(statement, baseName + "#", suffix, offset);
				return;
			}
			String name = suffix == null ? baseName : baseName + suffix;
			String fullName = _sheetName + "!" + name;
			if (_places.putIfAbsent(fullName, start) != null) {
				throw new StatementException(start, "'" + name + "' is already specified");
			}
			if (suffix != null) {
				String table = _sheetName + "!" + baseName + "#";
				int column = columnNumber(suffix.substring(suffix.indexOf('C') + 1), start);
				if (_tables.stream().anyMatch(input -> table.equals(input.sheetName() + "!" + input.tableName())
						&& input.firstColumn() <= column && column <= input.lastColumn())) {
					throw new StatementException(start, "'" + name + "' is already specified");
				}
				_cellsInColumn.putIfAbsent(table + "C" + column, name);
			}
			int bodyEnd = findBodyEnd(statement, offset);
			_values.put(fullName, readValue(readContent(statement, offset, bodyEnd)));
		}

		/**
		 * テーブルを丸ごと書いた文を読みます(DESIGN.md 5.14)。
		 * @param suffix 名前に付いた # か #R1C1:RxC7
		 */
		private void readTable(TextStatement statement, String tableName, String suffix, int offset) throws StatementException {
			Place start = new Place(statement, 0);
			Matcher range = INPUT_RANGE.matcher(suffix);
			if (!range.matches()) {
				throw new StatementException(start, "A table range in input values must be 'R1C1:RxCn': from row 1 to row x");
			}
			int firstColumn = range.group(1) == null ? 1 : Integer.parseInt(range.group(1));
			boolean toLastColumn = range.group(2) == null || range.group(2).equals("x");
			int columns = toLastColumn ? 0 : Integer.parseInt(range.group(2)) - firstColumn + 1;
			if (!toLastColumn && columns < 1) {
				throw new StatementException(start, "The last column must not be before the first column");
			}
			int bodyEnd = findBodyEnd(statement, offset);
			List<List<Value>> rows = new ArrayList<>();
			List<List<Content>> contents = readRows(statement, offset, bodyEnd, columns);
			for (List<Content> row : contents) {
				List<Value> values = new ArrayList<>();
				for (Content content : row) {
					values.add(readValue(content));
				}
				rows.add(values);
			}
			TableInput input = new TableInput(_sheetName, tableName, suffix.substring(1), firstColumn, toLastColumn, rows);
			// 残りの行も空にするので、列が重なれば、行に関係なく二重の指定になる
			for (int column = firstColumn; column <= input.lastColumn(); column++) {
				int current = column;
				String cell = _cellsInColumn.get(_sheetName + "!" + tableName + "C" + column);
				if (cell != null) {
					throw new StatementException(start, "'" + cell + "' is already specified");
				}
				if (_tables.stream().anyMatch(other -> other.sheetName().equals(_sheetName) && other.tableName().equals(tableName)
						&& other.firstColumn() <= current && current <= other.lastColumn())) {
					throw new StatementException(start, "Column " + column + " of '" + tableName + "' is already specified");
				}
			}
			_tables.add(input);
			_places.put(input.name(), start);
			for (int row = 0; row < contents.size(); row++) {
				for (int column = 0; column < contents.get(row).size(); column++) {
					_places.put(input.cellName(row + 1, firstColumn + column), contents.get(row).get(column).place());
				}
			}
		}

		private int findBodyEnd(TextStatement statement, int offset) {
			int bodyEnd = findAttributes(statement.text(), offset);
			if (bodyEnd < statement.text().length()) {
				addProblem(new Place(statement, bodyEnd), "Attributes cannot be written in input values");
			}
			return bodyEnd;
		}

		private int columnNumber(String text, Place place) throws StatementException {
			try {
				return Integer.parseInt(text);
			} catch (NumberFormatException e) {
				throw new StatementException(place, "Column number is too large");
			}
		}

		/**
		 * 値を1つ返します。式は誤りとして記録し、空の値を返します(誤りがあれば、値は使わない)。
		 */
		private Value readValue(Content content) {
			Value value = content.formula() == null ? null : literalOf(content.source(), content.formula());
			if (value == null && content.formula() instanceof Formula.Parsed) {
				addProblem(content.place(), "Expected a value but found a formula."
						+ " Write a number, \"text\", TRUE, FALSE, DATE \"...\" or DATETIME \"...\"");
			}
			// 読めない式は、readContent が誤りにしている
			return value == null ? new Value.Empty() : value;
		}

	}

}
