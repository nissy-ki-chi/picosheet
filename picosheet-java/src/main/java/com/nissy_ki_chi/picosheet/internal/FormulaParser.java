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
package com.nissy_ki_chi.picosheet.internal;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.Value;

/**
 * 計算式をパースするためのクラスです。
 * @author yusuke nishikawa
 *
 */
public final class FormulaParser {

	private static final String SHEETCELL_NAME_PATTERN = NamePatterns.SHEET_NAME + "!" + NamePatterns.CELL_NAME;
	private static final String SHEETGROUP_NAME_PATTERN = NamePatterns.SHEET_NAME + "!" + NamePatterns.GROUP_NAME;
	private static final String SHEETTABLE_NAME_WITH_ADDRESS_PATTERN = NamePatterns.SHEET_NAME + "!" + NamePatterns.FORMULA_TABLE_ADDRESS;
	private static final String SHEETTABLE_NAME_WITH_RANGE_PATTERN = NamePatterns.SHEET_NAME + "!" + NamePatterns.FORMULA_TABLE_RANGE;
	private static final String SHEETTABLE_NAME_PATTERN = NamePatterns.SHEET_NAME + "!" + NamePatterns.TABLE_NAME;
	private static final String SPACE_PATTERN = "\\s+";
	private static final String NUMERIC_PATTERN = "(([0-9]+\\.[0-9]*)|(\\.[0-9]+)|([0-9]+))";
	private static final String TRUE_FALSE_PATTERN = "true|false";
	/**
	 * 文字列のリテラル。中の "" は " 1文字を表す(DESIGN.md 5.7)。<br>
	 * 長い文字列でもスタックを使い切らず、閉じていない文字列を途中で切って読まないように、後戻りしない量指定子(*+)を使う。
	 */
	private static final String STRING_PATTERN = "\"[^\"]*+(?:\"\"[^\"]*+)*+\"";
	/**
	 * 日時のリテラル。DATE か DATETIME のすぐ後ろに文字列を書いたもの(DESIGN.md 5.7)
	 */
	private static final String DATETIME_PATTERN = "(?i:DATETIME|DATE)\\s*+" + STRING_PATTERN;
	/**
	 * 削除されたセルへの参照。行や列を削除したときに、式の中の参照をこれに書き換える(DESIGN.md 3.21)
	 */
	public static final String BROKEN_REFERENCE = "#REF!";
	private static final String FUNCTION_NAME_PATTERN = "[a-zA-Z][a-zA-Z0-9_]*\\(";
	private static final String ARITHMETIC_OPERATOR_PATTERN = "\\+|-|\\*|/|\\^";
	private static final String PARENTHESIS_PATTERN = "\\(|\\)";
	private static final String COMPARISON_OPERATOR_PATTERN = "<=|>=|<>|<|>|=";
	private static final String STRING_OPERATOR_PATTERN = "&";
	private static Pattern _cellRefPattern = Pattern.compile(
			SHEETTABLE_NAME_WITH_ADDRESS_PATTERN + "|" + NamePatterns.FORMULA_TABLE_ADDRESS + "|" +
			SHEETCELL_NAME_PATTERN + "|" + NamePatterns.CELL_NAME + "|" + NamePatterns.FORMULA_OFFSET_ADDRESS);
	private static Pattern _groupRefPattern = Pattern.compile(SHEETGROUP_NAME_PATTERN + "|" + NamePatterns.GROUP_NAME);
	private static Pattern _tableRefPattern = Pattern.compile(SHEETTABLE_NAME_WITH_RANGE_PATTERN + "|" + SHEETTABLE_NAME_PATTERN + "|" + NamePatterns.TABLE_NAME + "|" + NamePatterns.FORMULA_TABLE_RANGE + "|" + NamePatterns.FORMULA_CORNERS);
	private static Pattern _spacePattern = Pattern.compile(SPACE_PATTERN);
	private static Pattern _numericPattern = Pattern.compile(NUMERIC_PATTERN);
	private static Pattern _truefalsePattern = Pattern.compile(TRUE_FALSE_PATTERN, Pattern.CASE_INSENSITIVE);
	private static Pattern _stringPattern = Pattern.compile(STRING_PATTERN);
	private static Pattern _dateTimePattern = Pattern.compile(DATETIME_PATTERN);
	/** テーブルの範囲の書き間違い(t#C2、t#r1)の、# より後ろの部分 */
	private static final Pattern ROW_OR_COLUMN = Pattern.compile("([RrCc])([1-9][0-9]*)");
	private static Pattern _functionPattern = Pattern.compile(FUNCTION_NAME_PATTERN);

	/**
	 * tokenize() で使う、字句を1つ切り出すためのパターン。<br>
	 * 名前のパターンは長いものから順に試す(別シートのテーブルを、シート名!セル名 より先に試すなど)。
	 */
	private static final Pattern _tokenizePattern = Pattern.compile(SPACE_PATTERN + "|" +
														NUMERIC_PATTERN + "|" +
														STRING_PATTERN + "|" +
														DATETIME_PATTERN + "|" +
														BROKEN_REFERENCE + "|" +
														COMPARISON_OPERATOR_PATTERN + "|" +
														ARITHMETIC_OPERATOR_PATTERN + "|" +
														"%" + "|" +
														STRING_OPERATOR_PATTERN + "|" +
														PARENTHESIS_PATTERN + "|" +
														FUNCTION_NAME_PATTERN + "|" + "," + "|" +
														SHEETGROUP_NAME_PATTERN + "|" +
														SHEETTABLE_NAME_WITH_RANGE_PATTERN + "|" +
														SHEETTABLE_NAME_WITH_ADDRESS_PATTERN + "|" +
														SHEETTABLE_NAME_PATTERN + "|" +
														SHEETCELL_NAME_PATTERN + "|" +
														NamePatterns.GROUP_NAME + "|" +
														NamePatterns.FORMULA_TABLE_RANGE + "|" +
														NamePatterns.FORMULA_TABLE_ADDRESS + "|" +
														NamePatterns.TABLE_NAME + "|" +
														NamePatterns.FORMULA_CORNERS + "|" +
														NamePatterns.FORMULA_OFFSET_ADDRESS + "|" +
														NamePatterns.CELL_NAME);

	/**
	 * 記号の文字列から Symbol を引くための表
	 */
	private static final Map<String, Token.Operator.Symbol> _symbols = new HashMap<>();
	static {
		for (Token.Operator.Symbol symbol : Token.Operator.Symbol.values()) {
			_symbols.put(symbol.text(), symbol);
		}
	}

	/**
	 * 式の文字列を解析して、Formula を作ります。<br>
	 * 例外は投げず、読めなかった式は、誤りの位置と説明を持つ Formula.Invalid として返します。<br>
	 * 関数が登録されているかは確かめません(登録されていない関数を使う式も Formula.Parsed になります)。
	 * @param formulaString 式の文字列(先頭の = は含まない)
	 * @return 読めた場合は Formula.Parsed、読めなかった場合は Formula.Invalid
	 * @throws NullPointerException formulaString が null の場合
	 */
	public static Formula makeFormula(String formulaString) {
		return makeFormula(formulaString, Limits.MAX_FORMULA_LENGTH);
	}

	/**
	 * 参照を書き換えた式を解析します。名前や番号が長くなることがあるので、長さの上限は当てはめません(DESIGN.md 3.28)。
	 * @param formulaString 式の文字列(先頭の = は含まない)
	 */
	public static Formula makeRewrittenFormula(String formulaString) {
		return makeFormula(formulaString, Integer.MAX_VALUE);
	}

	private static Formula makeFormula(String formulaString, int maxLength) {
		Objects.requireNonNull(formulaString, "Formula string cannot be null");
		try {
			List<Token> tokens = tokenize(formulaString);
			// 長い文字列や負の数を1つだけ書いたものは、式ではなく値(DESIGN.md 5.5)
			if (formulaString.length() > maxLength && tokens.size() > 2) {
				throw new FormulaException("The formula is longer than " + maxLength + " characters", maxLength);
			}
			return new Formula.Parsed(formulaString, parse(tokens));
		} catch (FormulaException e) {
			return new Formula.Invalid(formulaString, e.getPosition(), e.getMessage());
		}
	}

	/**
	 * セルに入れる式を解析します。テーブルの外のセルの式では、行の相対参照などを誤りにします(DESIGN.md 3.25)。
	 * @param formulaString 式の文字列(先頭の = は含まない)
	 * @param inTable テーブルの中のセルの式なら true
	 * @return 読めた場合は Formula.Parsed、読めなかった場合は Formula.Invalid
	 */
	public static Formula makeFormula(String formulaString, boolean inTable) {
		Formula formula = makeFormula(formulaString);
		if (!inTable) {
			for (Expr reference : formula.references()) {
				String name = Formula.nameOf(reference);
				if (RelativeAddress.needsTable(name)) {
					return new Formula.Invalid(formulaString, reference.position(),
							"'" + name + "' at position " + reference.position() + " can only be used in a table cell");
				}
			}
		}
		return formula;
	}

	/**
	 * 式の文字列を字句(Token)に分けます。<br>
	 * AST を組み立てる解析処理の入力になります。
	 * <ul>
	 * <li>各 Token は、元の式の中の位置(0始まり)を持つ。</li>
	 * <li>+ と - が単項か二項かは判定しない。解析処理の側で決める。</li>
	 * <li>関数が登録されているかは確かめない。関数名は書かれたとおりに返す。</li>
	 * <li>関数名の直後の左括弧は、関数名とは別の Token にする。</li>
	 * <li>数値は丸めない。丸めは計算するときに行う。</li>
	 * <li>パーセント(%)を記号として扱う。</li>
	 * <li>日時のリテラル(DATE "2026-12-13" など)は、全体を1つの Token にする。</li>
	 * </ul>
	 * 字句の並びとして正しいか(括弧の対応など)は確かめません。空白は捨てます。
	 * @param formula 式の文字列(先頭の = は含まない)
	 * @return 字句の並び
	 * @throws FormulaException 字句として読めない文字がある場合や、日時のリテラルの中身が日時として読めない場合。getPosition() でその位置を得られる
	 */
	static List<Token> tokenize(String formula) throws FormulaException {
		List<Token> tokens = new ArrayList<>();
		Matcher match = _tokenizePattern.matcher(formula);
		int position = 0;

		while (position < formula.length()) {
			match.region(position, formula.length());
			if (!match.lookingAt()) {
				throw new FormulaException("Unexpected character '" + formula.charAt(position) + "' at position " + position, position);
			}
			String chunk = match.group();
			Token token = toToken(chunk, position);
			if (token instanceof Token.Function) {
				// 関数名の末尾の左括弧は、別の Token にする
				tokens.add(token);
				tokens.add(new Token.Operator(Token.Operator.Symbol.LEFT_PARENTHESIS, match.end() - 1));
			} else if (token != null) {
				tokens.add(token);
			}
			position = match.end();
		}
		return tokens;
	}

	/**
	 * セルの名前を式の中にそのまま書いたときに、セルの参照として読めるかを返します。<br>
	 * TRUE と FALSE は、セルの名前にできますが、式の中では真偽値になります。
	 * @param cellName セルの名前
	 * @return セルの参照として読める場合true
	 */
	public static boolean isReadAsReference(String cellName) {
		return _cellRefPattern.matcher(cellName).matches() && !_truefalsePattern.matcher(cellName).matches();
	}

	/**
	 * 切り出した字句の文字列を、種類に応じた Token にします。
	 * @param chunk 切り出した字句の文字列
	 * @param position 元の式の中の位置
	 * @return Token。空白の場合は null
	 * @throws FormulaException 日時のリテラルの中身が、日時として読めない場合
	 */
	private static Token toToken(String chunk, int position) throws FormulaException {
		Token.Operator.Symbol symbol = _symbols.get(chunk);
		if (symbol != null) {
			return new Token.Operator(symbol, position);
		}
		if (_spacePattern.matcher(chunk).matches()) {
			return null;
		}
		if (_numericPattern.matcher(chunk).matches()) {
			return new Token.Literal(new Value.Numeric(new BigDecimal(chunk)), position);
		}
		if (_stringPattern.matcher(chunk).matches()) {
			return new Token.Literal(new Value.Text(unquote(chunk)), position);
		}
		if (_dateTimePattern.matcher(chunk).matches()) {
			return new Token.Literal(toDateTime(chunk, position), position);
		}
		if (chunk.equals(BROKEN_REFERENCE)) {
			return new Token.Literal(new Value.Error(Value.ErrorKind.INVALID_REFERENCE, "The referenced cell was deleted"), position);
		}
		// 真偽値は、名前として切り出した文字列の全体が true か false の場合だけ(大文字と小文字は区別しない)
		if (_truefalsePattern.matcher(chunk).matches()) {
			return new Token.Literal(new Value.Bool(chunk.equalsIgnoreCase("true")), position);
		}
		if (_functionPattern.matcher(chunk).matches()) {
			return new Token.Function(chunk.substring(0, chunk.length() - 1), position);
		}
		if (_cellRefPattern.matcher(chunk).matches()) {
			// セル参照(アドレス付きのテーブル参照も含む)
			return new Token.Reference(chunk, position);
		}
		if (_groupRefPattern.matcher(chunk).matches()) {
			return new Token.GroupReference(chunk, position);
		}
		if (_tableRefPattern.matcher(chunk).matches()) {
			// テーブル参照(テーブル全体、もしくは範囲付き)
			return new Token.TableReference(chunk, position);
		}
		// _tokenizePattern に一致した文字列は、上のどれかに当てはまる
		throw new AssertionError("Unknown token: " + chunk);
	}

	/**
	 * 文字列のリテラルから、前後の " を除き、中の "" を " に戻します。
	 */
	private static String unquote(String literal) {
		return literal.substring(1, literal.length() - 1).replace("\"\"", "\"");
	}

	/**
	 * 日時のリテラルを値にします。<br>
	 * DATETIME は DateTimes.parse() で読める形をすべて受け付けます。DATE は日付だけの形を受け付け、時刻が書いてあれば誤りにします。
	 * @param chunk 日時のリテラルの全体(DATE "2026-12-13" など)
	 * @param position 元の式の中の位置
	 */
	private static Value.DateTime toDateTime(String chunk, int position) throws FormulaException {
		int quote = chunk.indexOf('"');
		String keyword = chunk.substring(0, quote).strip().toUpperCase(Locale.ROOT);
		String text = unquote(chunk.substring(quote));
		LocalDateTime dateTime = DateTimes.parse(text).orElseThrow(() -> new FormulaException(
				"Invalid " + keyword + " literal '" + text + "' at position " + position, position));
		// 日付だけの形は、長くても YYYY-MM-DD の10文字
		if (keyword.equals("DATE") && text.length() > "YYYY-MM-DD".length()) {
			throw new FormulaException("DATE literal '" + text + "' at position " + position
					+ " cannot have a time; use DATETIME", position);
		}
		return new Value.DateTime(dateTime);
	}

	/**
	 * 字句の並びから、式の構文木(Expr)を組み立てます。<br>
	 * 演算子の優先順位は Excel と同じで、Expr.Binary.BinaryOperatorType と Expr.Unary.UnaryOperatorType が持ちます。
	 * <ul>
	 * <li>単項の + と - は、他の演算子より先に計算する(-2^2 は 4)。</li>
	 * <li>% は後置の単項演算子で、単項の + と - の次に計算する。</li>
	 * <li>二項演算子は、^ も比較演算子も含めて、すべて左から順に計算する(2^3^2 は (2^3)^2、1&lt;x&lt;9 は (1&lt;x)&lt;9)。</li>
	 * <li>グループとテーブルの参照は、関数の引数にそのまま書く場合だけ使える。</li>
	 * </ul>
	 * 関数が登録されているかは確かめません。
	 * @param tokens tokenize() で分けた字句の並び
	 * @return 式の構文木の根
	 * @throws FormulaException 式として正しくない場合。getPosition() で、誤りのある字句の位置を得られる。
	 *         式が途中で終わっている場合は、最後の字句の位置(字句がなければ0)
	 */
	static Expr parse(List<Token> tokens) throws FormulaException {
		return new ExprBuilder(tokens).build();
	}

	/**
	 * 字句の並びから、再帰下降で Expr を組み立てます。二項演算子は優先順位の表を使って組み立てます(precedence climbing)。<br>
	 * 1つの式を組み立てるごとに作り、使い捨てにします。
	 */
	private static final class ExprBuilder {

		private final List<Token> _tokens;

		/**
		 * 次に読む字句の位置
		 */
		private int _index = 0;

		/**
		 * 今いる、括弧・関数・前置の符号の入れ子の深さ
		 */
		private int _nesting = 0;

		ExprBuilder(List<Token> tokens) {
			this._tokens = tokens;
		}

		/**
		 * 式全体を組み立てます。最後まで読み切れなかった場合は誤りです。
		 */
		Expr build() throws FormulaException {
			Expr expr = parseBinary(0);
			if (_index < _tokens.size()) {
				throw unexpected(_tokens.get(_index));
			}
			checkDepth(expr);
			return expr;
		}

		/**
		 * 木の深さが上限を超えないことを確かめます。深い木でも調べられるように、再帰を使いません。
		 */
		private static void checkDepth(Expr root) throws FormulaException {
			List<Expr> level = List.of(root);
			for (int depth = 0; !level.isEmpty(); depth++) {
				if (depth > Limits.MAX_TREE_DEPTH) {
					throw new FormulaException("The formula has more than " + Limits.MAX_TREE_DEPTH
							+ " chained or nested operations", level.get(0).position());
				}
				List<Expr> next = new ArrayList<>();
				for (Expr expr : level) {
					switch (expr) {
						case Expr.Unary unary -> next.add(unary.operand());
						case Expr.Binary binary -> {
							next.add(binary.leftOperand());
							next.add(binary.rightOperand());
						}
						case Expr.Function function -> next.addAll(function.arguments());
						default -> {
							// 参照と値は、下に節を持たない
						}
					}
				}
				level = next;
			}
		}

		/**
		 * 入れ子に入ります。出るときは _nesting を1減らします。
		 * @param token 入れ子の始まりの字句
		 */
		private void enter(Token token) throws FormulaException {
			if (++_nesting > Limits.MAX_NESTING) {
				throw new FormulaException("The formula is nested more than " + Limits.MAX_NESTING + " levels deep at position "
						+ token.position(), token.position());
			}
		}

		/**
		 * 優先順位が minPriority 以上の二項演算子からなる式を組み立てます。<br>
		 * 右側は優先順位を1つ上げて組み立てるので、同じ優先順位の演算子は左から順に結び付きます。
		 */
		private Expr parseBinary(int minPriority) throws FormulaException {
			// 左の被演算子が括弧で始まる場合もあるので、left.position() ではなく先頭の字句の位置を使う
			int start = _index;
			Expr left = parsePercent();
			while (true) {
				Expr.Binary.BinaryOperatorType type = binaryOperatorOf(peek());
				if (type == null || type.priority() < minPriority) {
					return left;
				}
				_index++;
				Expr right = parseBinary(type.priority() + 1);
				left = new Expr.Binary(type, left, right, positionAt(start));
			}
		}

		/**
		 * 後置の % を組み立てます(優先順位5)。
		 */
		private Expr parsePercent() throws FormulaException {
			int start = _index;
			Expr operand = parsePrefix();
			while (isNext(Token.Operator.Symbol.PERCENT)) {
				_index++;
				operand = new Expr.Unary(Expr.Unary.UnaryOperatorType.PERCENT, operand, positionAt(start));
			}
			return operand;
		}

		/**
		 * 前置の単項の + と - を組み立てます(優先順位6)。<br>
		 * 値や左括弧が来るはずの位置にある + と - を、単項演算子とします。
		 */
		private Expr parsePrefix() throws FormulaException {
			if (isNext(Token.Operator.Symbol.PLUS)) {
				Token sign = next();
				enter(sign);
				Expr operand = parsePrefix();
				_nesting--;
				return new Expr.Unary(Expr.Unary.UnaryOperatorType.PLUS, operand, sign.position());
			}
			if (isNext(Token.Operator.Symbol.MINUS)) {
				Token sign = next();
				enter(sign);
				Expr operand = parsePrefix();
				_nesting--;
				return new Expr.Unary(Expr.Unary.UnaryOperatorType.NEGATE, operand, sign.position());
			}
			return parsePrimary();
		}

		/**
		 * 値、参照、括弧で囲んだ式、関数の呼び出しを組み立てます。
		 */
		private Expr parsePrimary() throws FormulaException {
			Token token = next();
			return switch (token) {
				case Token.Literal literal -> new Expr.Literal(literal.value(), literal.position());
				case Token.Reference reference -> new Expr.Reference(reference.reference(), reference.position());
				case Token.GroupReference group -> throw rangeNotAllowed(group);
				case Token.TableReference table -> throw misusedTable(table);
				case Token.Function function -> parseFunction(function);
				case Token.Operator operator when operator.symbol() == Token.Operator.Symbol.LEFT_PARENTHESIS -> {
					enter(operator);
					Expr inner = parseBinary(0);
					_nesting--;
					expect(Token.Operator.Symbol.RIGHT_PARENTHESIS);
					yield inner;
				}
				case Token.Operator operator -> throw unexpected(operator);
			};
		}

		/**
		 * 関数の呼び出しを組み立てます。関数名の字句はもう読んであります。
		 */
		private Expr parseFunction(Token.Function function) throws FormulaException {
			expect(Token.Operator.Symbol.LEFT_PARENTHESIS);
			enter(function);
			List<Expr> arguments = new ArrayList<>();
			if (!isNext(Token.Operator.Symbol.RIGHT_PARENTHESIS)) {
				do {
					arguments.add(parseArgument());
				} while (accept(Token.Operator.Symbol.COMMA));
			}
			expect(Token.Operator.Symbol.RIGHT_PARENTHESIS);
			_nesting--;
			return new Expr.Function(function.functionName(), arguments, function.position());
		}

		/**
		 * 関数の引数を1つ組み立てます。<br>
		 * グループとテーブルの参照は、引数にそのまま書いた場合(直後がカンマか右括弧の場合)だけ使えます。
		 */
		private Expr parseArgument() throws FormulaException {
			Token token = peek();
			if ((token instanceof Token.GroupReference || token instanceof Token.TableReference) && isArgumentEnd(_index + 1)) {
				_index++;
				return switch (token) {
					case Token.GroupReference group -> new Expr.GroupReference(group.groupReference(), group.position());
					case Token.TableReference table -> new Expr.TableReference(table.tableReference(), table.position());
					default -> throw new AssertionError(token);
				};
			}
			return parseBinary(0);
		}

		/**
		 * 指定した位置の字句が、引数の終わり(カンマか右括弧)かどうかを返します。
		 */
		private boolean isArgumentEnd(int index) {
			if (index >= _tokens.size()) {
				return false;
			}
			return _tokens.get(index) instanceof Token.Operator operator
					&& (operator.symbol() == Token.Operator.Symbol.COMMA || operator.symbol() == Token.Operator.Symbol.RIGHT_PARENTHESIS);
		}

		/**
		 * 指定した番号の字句の、元の式の中の位置を返します。部分の木の先頭の位置を求めるのに使います。
		 */
		private int positionAt(int index) {
			return _tokens.get(index).position();
		}

		/**
		 * 次の字句を返します。読む位置は進めません。最後まで読んでいたら null を返します。
		 */
		private Token peek() {
			return _index < _tokens.size() ? _tokens.get(_index) : null;
		}

		/**
		 * 次の字句を返し、読む位置を進めます。最後まで読んでいたら誤りです。
		 */
		private Token next() throws FormulaException {
			if (_index >= _tokens.size()) {
				throw unexpectedEnd();
			}
			return _tokens.get(_index++);
		}

		/**
		 * 次の字句が指定した記号かどうかを返します。
		 */
		private boolean isNext(Token.Operator.Symbol symbol) {
			return peek() instanceof Token.Operator operator && operator.symbol() == symbol;
		}

		/**
		 * 次の字句が指定した記号なら読み進めて true を、そうでなければ false を返します。<br>
		 * 省略できる字句（引数の間の , など）に使います。違う字句でも誤りにはせず、読む位置も進めません。
		 * 必ずある字句には {@link #expect(Token.Operator.Symbol)} を使います。
		 * @param symbol 読みたい記号
		 * @return 読み進めた場合は true
		 */
		private boolean accept(Token.Operator.Symbol symbol) {
			if (isNext(symbol)) {
				_index++;
				return true;
			}
			return false;
		}

		/**
		 * 次の字句が指定した記号であることを確かめて、読み進めます。<br>
		 * 必ずある字句（閉じ括弧の ) など）に使います。省略できる字句には {@link #accept(Token.Operator.Symbol)} を使います。
		 * @param symbol 次にあるはずの記号
		 * @throws FormulaException 次の字句が指定した記号でない場合（その字句の位置）、
		 *             または式が途中で終わっている場合（最後の字句の位置）
		 */
		private void expect(Token.Operator.Symbol symbol) throws FormulaException {
			Token token = next();
			if (!(token instanceof Token.Operator operator && operator.symbol() == symbol)) {
				throw unexpected(token);
			}
		}

		/**
		 * 字句が二項演算子なら、その種類を返します。そうでなければ null を返します。
		 */
		private static Expr.Binary.BinaryOperatorType binaryOperatorOf(Token token) {
			if (!(token instanceof Token.Operator operator)) {
				return null;
			}
			return switch (operator.symbol()) {
				case PLUS -> Expr.Binary.BinaryOperatorType.PLUS;
				case MINUS -> Expr.Binary.BinaryOperatorType.MINUS;
				case TIMES -> Expr.Binary.BinaryOperatorType.TIMES;
				case DIVIDE -> Expr.Binary.BinaryOperatorType.DIVIDE;
				case POWER -> Expr.Binary.BinaryOperatorType.POWER;
				case CONCATENATE -> Expr.Binary.BinaryOperatorType.CONCATENATE;
				case LESS_THAN -> Expr.Binary.BinaryOperatorType.LESS_THAN;
				case LESS_EQUAL -> Expr.Binary.BinaryOperatorType.LESS_EQUAL;
				case EQUALS -> Expr.Binary.BinaryOperatorType.EQUALS;
				case NOT_EQUALS -> Expr.Binary.BinaryOperatorType.NOT_EQUALS;
				case GREATER_EQUAL -> Expr.Binary.BinaryOperatorType.GREATER_EQUAL;
				case GREATER_THAN -> Expr.Binary.BinaryOperatorType.GREATER_THAN;
				case PERCENT, COMMA, LEFT_PARENTHESIS, RIGHT_PARENTHESIS -> null;
			};
		}

		private static FormulaException unexpected(Token token) {
			return new FormulaException("Unexpected '" + textOf(token) + "' at position " + token.position(), token.position());
		}

		private FormulaException unexpectedEnd() {
			int position = _tokens.isEmpty() ? 0 : _tokens.get(_tokens.size() - 1).position();
			return new FormulaException("Formula ends unexpectedly", position);
		}

		private static FormulaException rangeNotAllowed(Token token) {
			return new FormulaException("'" + textOf(token) + "' at position " + token.position()
					+ " can only be used by itself as a function argument", token.position());
		}

		/**
		 * 書けない場所にあるテーブルの参照の誤りを作ります。<br>
		 * t#C2 は t# と C2 の2つの字句になるので、すぐ後ろに名前が続いていれば、範囲の書き間違いとして正しい書き方を知らせます。
		 */
		private FormulaException misusedTable(Token.TableReference table) {
			String name = table.tableReference();
			if (!(name.endsWith("#") && peek() instanceof Token.Reference next
					&& next.position() == table.position() + name.length())) {
				return rangeNotAllowed(table);
			}
			Matcher wrong = ROW_OR_COLUMN.matcher(next.reference());
			String hint;
			if (!wrong.matches()) {
				hint = name + "R1C2 for a cell, " + name + "RxC2 for a column or " + name + "R1Cx for a row";
			} else if (wrong.group(1).equalsIgnoreCase("C")) {
				hint = name + "RxC" + wrong.group(2) + " for the whole column";
			} else {
				hint = name + "R" + wrong.group(2) + "Cx for the whole row";
			}
			return new FormulaException("'" + name + next.reference() + "' at position " + table.position()
					+ " is not a valid range. Write " + hint, table.position());
		}

		/**
		 * 誤りの説明に使う、字句の文字列を返します。
		 */
		private static String textOf(Token token) {
			return switch (token) {
				case Token.Operator operator -> operator.symbol().text();
				case Token.Function function -> function.functionName();
				case Token.Reference reference -> reference.reference();
				case Token.GroupReference group -> group.groupReference();
				case Token.TableReference table -> table.tableReference();
				case Token.Literal literal -> switch (literal.value()) {
					case Value.Numeric numeric -> numeric.value().toPlainString();
					case Value.Text text -> "\"" + text.value().replace("\"", "\"\"") + "\"";
					case Value.Bool bool -> bool.value().toString().toUpperCase();
					case Value.Empty empty -> "";
					case Value.DateTime dateTime -> "DATETIME \"" + DateTimes.format(dateTime.value()) + "\"";
					// 式の中にエラー値は書けないので、字句が持つことはない
					case Value.Error error -> throw new AssertionError("Token cannot hold an error: " + error);
				};
			};
		}
	}
}
