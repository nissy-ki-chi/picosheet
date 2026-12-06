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
package com.nissy_ki_chi.picosheet.core;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Stack;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.core.Element.ElementType;
import com.nissy_ki_chi.picosheet.core.Element.ErrorType;
import com.nissy_ki_chi.picosheet.core.Element.Operator;




/**
 * 計算式をパースするためのクラスです。
 * @author yusuke nishikawa
 *
 */
class FormulaParser {

	private static final String SHEETCELL_NAME_PATTERN = Sheet.SHEET_NAME_PATTERN + "!" + Cell.CELL_NAME_PATTERN;
	private static final String SHEETGROUP_NAME_PATTERN = Sheet.SHEET_NAME_PATTERN + "!" + Group.GROUP_NAME_PATTERN;
	private static final String SHEETTABLE_NAME_WITH_ADDRESS_PATTERN = Sheet.SHEET_NAME_PATTERN + "!" + Table.TABLE_NAME_WITH_ADDRESS_PATTERN;
	private static final String SHEETTABLE_NAME_WITH_RANGE_PATTERN = Sheet.SHEET_NAME_PATTERN + "!" + Table.TABLE_NAME_WITH_RANGE_PATTERN;
	private static final String SHEETTABLE_NAME_PATTERN = Sheet.SHEET_NAME_PATTERN + "!" + Table.TABLE_NAME_PATTERN;
	private static final String SPACE_PATTERN = "\\s+";
	private static final String NUMERIC_PATTERN = "(([0-9]+\\.[0-9]*)|(\\.[0-9]+)|([0-9]+))";
	private static final String TRUE_FALSE_PATTERN = "true|false";
	private static final String STRING_PATTERN = "\"[^\"]*\"";
	private static final String FUNCTION_NAME_PATTERN = "[a-zA-Z][a-zA-Z0-9_]*\\(";
	private static final String ARITHMETIC_OPERATOR_PATTERN = "\\+|-|\\*|/|\\^";
	private static final String PARENTHESIS_PATTERN = "\\(|\\)";
	private static final String COMPARISON_OPERATOR_PATTERN = "<=|>=|<>|<|>|=";
	private static final String STRING_OPERATOR_PATTERN = "&";
	private static Pattern _tokens = Pattern.compile(SPACE_PATTERN + "|" +
														NUMERIC_PATTERN + "|" +
														STRING_PATTERN + "|" +
														COMPARISON_OPERATOR_PATTERN + "|" +
														ARITHMETIC_OPERATOR_PATTERN + "|" +
														STRING_OPERATOR_PATTERN + "|" +
														PARENTHESIS_PATTERN + "|" +
														FUNCTION_NAME_PATTERN + "|" + "," + "|" +
														SHEETGROUP_NAME_PATTERN + "|" +
														SHEETTABLE_NAME_WITH_RANGE_PATTERN + "|" +
														SHEETTABLE_NAME_WITH_ADDRESS_PATTERN + "|" +
														SHEETTABLE_NAME_PATTERN + "|" +
														SHEETCELL_NAME_PATTERN + "|" +
														Group.GROUP_NAME_PATTERN + "|" +
														Table.TABLE_NAME_WITH_RANGE_PATTERN + "|" +
														Table.TABLE_NAME_WITH_ADDRESS_PATTERN + "|" +
														Table.TABLE_NAME_PATTERN + "|" +
														Cell.CELL_NAME_PATTERN);
	private static Pattern _cellRefPattern = Pattern.compile(
			SHEETTABLE_NAME_WITH_ADDRESS_PATTERN + "|" + Table.TABLE_NAME_WITH_ADDRESS_PATTERN + "|" +
			SHEETCELL_NAME_PATTERN + "|" + Cell.CELL_NAME_PATTERN);
	private static Pattern _groupRefPattern = Pattern.compile(SHEETGROUP_NAME_PATTERN + "|" + Group.GROUP_NAME_PATTERN);
	private static Pattern _tableRefPattern = Pattern.compile(SHEETTABLE_NAME_WITH_RANGE_PATTERN + "|" + SHEETTABLE_NAME_PATTERN + "|" + Table.TABLE_NAME_PATTERN + "|" + Table.TABLE_NAME_WITH_RANGE_PATTERN);
	private static Pattern _spacePattern = Pattern.compile(SPACE_PATTERN);
	private static Pattern _numericPattern = Pattern.compile(NUMERIC_PATTERN);
	private static Pattern _truefalsePattern = Pattern.compile(TRUE_FALSE_PATTERN, Pattern.CASE_INSENSITIVE);
	private static Pattern _stringPattern = Pattern.compile(STRING_PATTERN);
	private static Pattern _functionPattern = Pattern.compile(FUNCTION_NAME_PATTERN);

	/**
	 * tokenize() で使う、字句を1つ切り出すためのパターン。<br>
	 * split() の _tokens に、パーセント(%)を加えたもの。
	 * 名前のパターンは長いものから順に試す(別シートのテーブルを、シート名!セル名 より先に試すなど)。
	 */
	private static final Pattern _tokenizePattern = Pattern.compile(SPACE_PATTERN + "|" +
														NUMERIC_PATTERN + "|" +
														STRING_PATTERN + "|" +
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
														Group.GROUP_NAME_PATTERN + "|" +
														Table.TABLE_NAME_WITH_RANGE_PATTERN + "|" +
														Table.TABLE_NAME_WITH_ADDRESS_PATTERN + "|" +
														Table.TABLE_NAME_PATTERN + "|" +
														Cell.CELL_NAME_PATTERN);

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
	static Formula makeFormula(String formulaString) {
		Objects.requireNonNull(formulaString, "Formula string cannot be null");
		try {
			return new Formula.Parsed(formulaString, parse(tokenize(formulaString)));
		} catch (FormulaException e) {
			return new Formula.Invalid(formulaString, e.getPosition(), e.getMessage());
		}
	}

	/**
	 * 式の文字列を字句(Token)に分けます。<br>
	 * split() を元にしたもので、AST を組み立てる解析処理の入力になります。split() との違いは次のとおりです。
	 * <ul>
	 * <li>各 Token は、元の式の中の位置(0始まり)を持つ。</li>
	 * <li>+ と - が単項か二項かは判定しない。解析処理の側で決める。</li>
	 * <li>関数が登録されているかは確かめない。関数名は書かれたとおりに返す。</li>
	 * <li>関数名の直後の左括弧は、関数名とは別の Token にする。</li>
	 * <li>数値は MathContext で丸めない。丸めは計算するときに行う。</li>
	 * <li>パーセント(%)を記号として扱う。</li>
	 * </ul>
	 * 字句の並びとして正しいか(括弧の対応など)は確かめません。空白は捨てます。
	 * @param formula 式の文字列(先頭の = は含まない)
	 * @return 字句の並び
	 * @throws FormulaException 字句として読めない文字がある場合。getPosition() でその位置を得られる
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
	 * 切り出した字句の文字列を、種類に応じた Token にします。
	 * @param chunk 切り出した字句の文字列
	 * @param position 元の式の中の位置
	 * @return Token。空白の場合は null
	 */
	private static Token toToken(String chunk, int position) {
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
			return new Token.Literal(new Value.Text(chunk.substring(1, chunk.length() - 1)), position);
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
			return expr;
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
				int position = next().position();
				return new Expr.Unary(Expr.Unary.UnaryOperatorType.PLUS, parsePrefix(), position);
			}
			if (isNext(Token.Operator.Symbol.MINUS)) {
				int position = next().position();
				return new Expr.Unary(Expr.Unary.UnaryOperatorType.NEGATE, parsePrefix(), position);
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
				case Token.TableReference table -> throw rangeNotAllowed(table);
				case Token.Function function -> parseFunction(function);
				case Token.Operator operator when operator.symbol() == Token.Operator.Symbol.LEFT_PARENTHESIS -> {
					Expr inner = parseBinary(0);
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
			List<Expr> arguments = new ArrayList<>();
			if (!isNext(Token.Operator.Symbol.RIGHT_PARENTHESIS)) {
				do {
					arguments.add(parseArgument());
				} while (accept(Token.Operator.Symbol.COMMA));
			}
			expect(Token.Operator.Symbol.RIGHT_PARENTHESIS);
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
					+ " can only be used as a function argument", token.position());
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
					case Value.Text text -> "\"" + text.value() + "\"";
					case Value.Bool bool -> bool.value().toString().toUpperCase();
					case Value.Empty empty -> "";
					// 式の中に日時やエラー値は書けないので、字句が持つことはない
					case Value.DateTime dateTime -> throw new AssertionError("Token cannot hold a date-time: " + dateTime);
					case Value.Error error -> throw new AssertionError("Token cannot hold an error: " + error);
				};
			};
		}
	}

	private enum InvokerOpType {
		FUNCTION,
		LEFT_PARENTHESIS,
		NOTHING;
	}

	/**
	 * 文字列をトークンごとに分割します
	 * @param calcString 分割対象の式の文字列
	 * @param mc MathContextオブジェクト
	 * @param funcFactory 関数インスタンスを生成するファクトリオブジェクト
	 * @return トークンごとに分割されたElement配列
	 */
	static Element[] split(String calcString, MathContext mc, FunctionFactory funcFactory) {

		// 文字列をトークンに分解する
		List<Element> list = new ArrayList<Element>();
		Matcher match = _tokens.matcher(calcString);
		String chunkStr;
		int nextStartIndex = 0;

		boolean containsFunction = false;
		boolean splitSuccess = true;

		while (match.find()) {
			// マッチした最初の文字位置は、nextStartIndexの文字位置でなければならない。
			// そうでない場合、nextStartIndexからstartまでの間の文字列が式の正規表現にマッチしていない。
			if ((nextStartIndex) != match.start()) {
				// マッチしない文字列が見つかった。エラー
				list.clear();
				containsFunction = false;
				list.add(Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA));
				splitSuccess = false;
				break;
			}

			// マッチした文字列をトークンとして格納
			// つまり、オペレータをトークンとして格納する
			chunkStr = match.group();

			// 空文字列とマッチした場合、何もしない
			if (chunkStr.length() == 0) {
				continue;
			}

			// マッチした文字列に応じて処理
			if (chunkStr.equals("+") || chunkStr.equals("-")) {
				// +,- の場合、単項演算子か二項演算子かの判断が必要
				boolean isUnary = false;
				if (list.size() == 0) {
					// 式の左端に現れた場合、単項演算子
					isUnary = true;
				} else {
					Element leftElem = list.get(list.size()-1);
					//トークンの左隣が関数もしくはオペレータの場合
					// 左隣が+,-,*,/,^,&,関数、左括弧,比較演算子の場合は単項演算子
					if (leftElem.getType() == ElementType.FUNCTION) {
						isUnary = true;
					} else if (leftElem.getType() == ElementType.OPERATOR) {
						switch(list.get(list.size()-1).getOperator()) {
							case COMMA:
							case PLUS:
							case MINUS:
							case TIMES:
							case DIVIDE:
							case POWER:
							case CONCATENATE:
							case UNARY_PLUS:
							case UNARY_MINUS:
							case LEFT_PARENTHESIS:
							case LESS_THAN:
							case LESS_EQUAL:
							case EQUALS:
							case NOT_EQUALS:
							case GRATOR_THAN:
							case GRATER_EQUAL:
								isUnary = true;
								break;
							default:
								// それ以外の場合は二項演算子
								isUnary = false;
						}
					} else {
						// トークンの左隣が関数もしくはオペレータでない場合、二項演算子
						isUnary = false;
					}
				}

				// 単項/二項演算子別にElementを生成する
				if (isUnary) {
					if (chunkStr.equals("+")) {
						list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.UNARY_PLUS));
					} else {
						list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.UNARY_MINUS));
					}
				} else {
					if (chunkStr.equals("+")) {
						list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.PLUS));
					} else {
						list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.MINUS));
					}
				}
			}else if (chunkStr.equals("*")){
				// *
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.TIMES));
			}else if (chunkStr.equals("/")) {
				// /
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.DIVIDE));
			}else if (chunkStr.equals("^")) {
				// ^
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.POWER));
			}else if (chunkStr.equals("<")) {
				// <
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.LESS_THAN));
			}else if (chunkStr.equals(">")) {
				// >
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.GRATOR_THAN));
			}else if (chunkStr.equals("<=")) {
				// <=
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.LESS_EQUAL));
			}else if (chunkStr.equals(">=")) {
				// >=
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.GRATER_EQUAL));
			}else if (chunkStr.equals("<>")) {
				// <>
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.NOT_EQUALS));
			}else if (chunkStr.equals("=")) {
				// =
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.EQUALS));
			}else if (_truefalsePattern.matcher(chunkStr).matches()) {
				// true/false
				if (chunkStr.equalsIgnoreCase("TRUE")) {
					list.add(Element.newElement(ElementType.BOOLEAN, true));
				} else {
					list.add(Element.newElement(ElementType.BOOLEAN, false));
				}
			}else if (chunkStr.equals("&")) {
				// &
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.CONCATENATE));
			}else if (_cellRefPattern.matcher(chunkStr).matches()) {
				// 参照(アドレス付きテーブル参照も含む)
				list.add(Element.newElement(ElementType.REFERENCE, chunkStr));
			}else if (_groupRefPattern.matcher(chunkStr).matches()) {
				// グループ参照
				list.add(Element.newElement(ElementType.GROUP_REFERENCE, chunkStr));
			}else if (_tableRefPattern.matcher(chunkStr).matches()) {
				// テーブル参照(テーブルのみ、もしくは範囲付きテーブル)
				list.add(Element.newElement(ElementType.TABLE_REFERENCE, chunkStr));
			}else if (chunkStr.equals("(")) {
				// 左括弧
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.LEFT_PARENTHESIS));
			}else if (_functionPattern.matcher(chunkStr).matches()) {
				// 関数
				// chunkStrの末尾には左括弧が付いている。ElementのValueにはこれを除いてセットする。
				String functionName = chunkStr.substring(0, chunkStr.length()-1);
				if (funcFactory.hasFunction(functionName)) {
					list.add(Element.newElement(ElementType.FUNCTION, functionName));
					containsFunction = true;
				} else {
					list.clear();
					containsFunction = false;
					list.add(Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA));
					splitSuccess = false;
					break;
				}
			}else if (chunkStr.equals(")")) {
				// 右括弧
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.RIGHT_PARENTHESIS));
			}else if (chunkStr.equals(",")) {
				// カンマ
				list.add(Element.newElement(ElementType.OPERATOR, Element.Operator.COMMA));
			}else if (_numericPattern.matcher(chunkStr).matches()) {
				// 数値
				list.add(Element.newElement(ElementType.NUMBER, new BigDecimal(chunkStr, mc)));
			}else if (_stringPattern.matcher(chunkStr).matches()) {
				// 文字列
				String stripped = chunkStr.substring(1, chunkStr.length() -1);
				list.add(Element.newElement(ElementType.STRING, stripped));
			}else if (_spacePattern.matcher(chunkStr).matches()) {
				// 空白文字
				// Elementは作成しない
			}else {
				// それ以外の場合想定しないオペレータである。
				assert false: "unknown operator " + chunkStr;
			}

			// nextStartIndexを更新
			nextStartIndex = match.end();
		}

		if (splitSuccess) {
			// 式文字列の最後までマッチしたか？
			if (nextStartIndex != calcString.length()) {
				// 文字列の末尾にマッチしない文字列がある。エラー
				list.clear();
				containsFunction = false;
				list.add(Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA));
			}
	
			// 式の中に関数が含まれていて、かつlistのサイズが1以上の場合
			if (containsFunction && list.size() > 1) {
				// 引数のある関数の場合、関数の直後にカンマを1つ追加し、引数の数とカンマの数を合わせる
				for (int i = list.size() -1; i >= 0; i--) {
					Element elem = list.get(i);
					// エレメントが関数で、かつ式の右端でない場合
					if ((elem.getType() == ElementType.FUNCTION) && (i < (list.size() -1))) {
						Element rightElem = list.get(i+1);
						// 関数の右隣のエレメントが右括弧でない場合(=関数に引数がある場合)
						if (!(rightElem.getType() == ElementType.OPERATOR && rightElem.getOperator() == Operator.RIGHT_PARENTHESIS)) {
							// 関数の右隣にカンマを挿入
							list.add(i+1, Element.newElement(ElementType.OPERATOR, Operator.COMMA));
						}
					}
				}
			}
		}

		// 処理結果をElement型の配列にして返す
		Element[] retStrArray = new Element[list.size()];
		retStrArray = list.toArray(retStrArray);
		return retStrArray;
	}


	/**
	 * 中置記法の順に並べられたElementの配列が、中置記法式として正しいかチェックします。
	 * @param infixElem チェック対象となる、中置記法式の順に配置されたElement配列
	 * @return 中置記法式として正しい場合空文字、正しくない場合場合エラーメッセージ文字列
	 */
	static Element checkInfixNotation(Element[] infixElem) {
		IndexInfo indexInfo = new IndexInfo(0, infixElem.length);
		return checkInfixNotation_doCheck(infixElem, indexInfo, null);
	}

	private static class IndexInfo{
		/**
		 * checkInfixNotation関数の中で使われるインナークラスです
		 */
		int startIndex = 0;
		int endIndex = 0;

		/**
		 * 開始インデックス位置、終了インデックス位置を示してオブジェクトを初期化します
		 * @param startIndex 開始インデックス位置 checkInfixNotation関数(実際には、そこから呼び出される
		 * 再帰処理を行うcheckInfixNotation_doCheck関数)がチェックを開始するインデックス位置
		 * @param endIndex 再帰呼び出しから復帰する際、再帰した関数上で最後にチェックしたインデックス位置
		 */
		IndexInfo(int startIndex,int endIndex) {
			this.startIndex = startIndex;
			this.endIndex = endIndex;
		}
	}

	/**
	 * checkInfixNotation関数から呼び出される、チェック関数本体
	 * @param infixElem チェック対象となる、中置記法式の順に配置されたElement配列
	 * @param indexInfo このメソッド呼び出しでチェックを開始する位置の記録されたオブジェクト
	 * @param opType このメソッドの呼び出し元メソッドが再帰呼び出しを行うきっかけとなったオペレータのタイプ。
	 * OPERATOR.functionあるいはOperator.leftparenthesis
	 * @return 中置記法式として正しい場合null、正しくない場合場合エラーのElementオブジェクト
	 */
	private static Element checkInfixNotation_doCheck(Element[] infixElem, IndexInfo indexInfo, InvokerOpType opType) {

		// indexInfo.startIndexから最後までループ
		for(int i = indexInfo.startIndex; i <= infixElem.length-1; i++) {
			// チェック対象のエレメントと、前後のエレメントを取得
			// 先頭もしくは末尾のエレメントの場合、その前、あるいは後ろのエレメントとしてnullが得られる
			Element checkElem = infixElem[i];
			Element beforeElem = getBeforeElem(infixElem, i);
			Element afterElem = getAfterElem(infixElem, i);
			// エレメントのタイプで判断
			switch (checkElem.getType()) {
			case DATE:
			case NUMBER:
			case STRING:
			case REFERENCE:
			case BOOLEAN:
				// 日付、数値、文字列、参照、グループ参照の場合、前後がオペレータあるいはnullでなければならない
				if ((beforeElem == null ||beforeElem.getType() == ElementType.OPERATOR) &&
						(afterElem == null || afterElem.getType() == ElementType.OPERATOR)) {
					// OK
					break;
				} else {
					// NG
					return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
				}
			case GROUP_REFERENCE:
			case TABLE_REFERENCE:
				// グループ参照もしくはテーブル参照の場合、関数呼び出しの中に存在し、前後がカンマあるいはnullでなければならない
				if (opType == InvokerOpType.FUNCTION &&
						(
							(beforeElem == null || (beforeElem.getType() == ElementType.OPERATOR) && (beforeElem.getOperator() == Operator.COMMA)) ||
							(afterElem == null || (afterElem.getType() == ElementType.OPERATOR) && (afterElem.getOperator() == Operator.COMMA))
						)) {
					// OK
					break;
				} else {
					// NG
					return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
				}
			case FUNCTION:
				// 関数の場合、前がオペレータ(算術/論理/文字列演算子、左括弧、カンマのいずれか)あるいはnullでなければならない
				if ((beforeElem == null) ||
						((beforeElem.getType() == ElementType.OPERATOR) &&
								(beforeElem.getOperator().isArithmeticOperator() ||
								beforeElem.getOperator().isComparisonOperator() ||
								beforeElem.getOperator().isStringOperator() ||
								beforeElem.getOperator() == Operator.LEFT_PARENTHESIS ||
								beforeElem.getOperator() == Operator.COMMA)
						)
					) {
					// OK. 何もしない
				} else {
					// NG
					return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
				}
				// オペレータの種類に関数あるいは左括弧を指定してこの処理を呼び出す(再帰)
				indexInfo.startIndex = i+1;
				{
					Element elem;
					elem = checkInfixNotation_doCheck(infixElem, indexInfo, InvokerOpType.FUNCTION);
					if (elem == null) {
						// チェック位置を再帰呼び出しチェックを行った最後のエレメント位置にする
						indexInfo.startIndex = indexInfo.endIndex;
						i = indexInfo.endIndex;
					} else {
						// elemがnullでない(=再帰呼び出しでエラーがあった)場合、retStrを返す
						return elem;
					}
				}
				break;
			case OPERATOR:
				// オペレータの場合、さらにオペレータの種類で判断
				switch(checkElem.getOperator()) {
				case UNARY_PLUS:
				case UNARY_MINUS:
					// 単項演算子＋－の場合、後ろのエレメントが数値、参照、単項演算子＋－、関数、左括弧のいずれか
					// nullはNG
					if (afterElem == null) {
						// NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}

					if (afterElem.getType() == ElementType.NUMBER ||
						afterElem.getType() == ElementType.REFERENCE ||
						afterElem.getType() == ElementType.FUNCTION ||
							(afterElem.getType() == ElementType.OPERATOR &&
								afterElem.getOperator() == Operator.UNARY_PLUS ||
								afterElem.getOperator() == Operator.UNARY_MINUS ||
								afterElem.getOperator() == Operator.LEFT_PARENTHESIS)) {
						// OK
					} else {
						// NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}
					break;

				case PLUS:
				case MINUS:
				case TIMES:
				case DIVIDE:
				case POWER:
					// 四則演算子、べき乗の場合、前：数値、参照、関数、右括弧  後：数値、参照、関数、左括弧、単項演算子＋－であること
					// nullはNG
					if (beforeElem == null || afterElem == null) {
						// NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}

					if (isSuitableElementsOfArithmetic(beforeElem, afterElem)) {
						// OK
					} else {
						// NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}
					break;

				case EQUALS:
				case NOT_EQUALS:
				case LESS_THAN:
				case LESS_EQUAL:
				case GRATOR_THAN:
				case GRATER_EQUAL:
					// 比較演算子の場合、四則演算子のルールに加えてブーリアン型でもよい
					// nullはNG
					if (beforeElem == null || afterElem == null) {
						// NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}

					if (isSuitableElementsOfComparison(beforeElem, afterElem)) {
						// OK
					} else {
						// NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}
					break;

				case CONCATENATE:
					// 文字列結合演算子の場合、チェックは比較演算子と同じ
					// nullはNG
					if (beforeElem == null || afterElem == null) {
						// NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}

					if (isSuitableElementsOfString(beforeElem, afterElem)) {
						// OK
					} else {
						// NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}
					break;

				case LEFT_PARENTHESIS:
					// 左括弧の場合、前がオペレータ(算術/論理/文字列演算子、左括弧、カンマのいずれか)あるいはnullでなければならない
					if ((beforeElem == null) ||
							((beforeElem.getType() == ElementType.OPERATOR) &&
									(beforeElem.getOperator().isArithmeticOperator() ||
									beforeElem.getOperator().isComparisonOperator() ||
									beforeElem.getOperator().isStringOperator() ||
									beforeElem.getOperator() == Operator.LEFT_PARENTHESIS ||
									beforeElem.getOperator() == Operator.COMMA)
							)
						) {
						// OK. 何もしない
					} else {
						// NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}
					// オペレータの種類に関数あるいは左括弧を指定してこの処理を呼び出す(再帰)
					indexInfo.startIndex = i+1;
					{
						Element elem;
						elem = checkInfixNotation_doCheck(infixElem, indexInfo, InvokerOpType.LEFT_PARENTHESIS);
						if (elem == null) {
							//　startIndexとendIndexが同じ…括弧内に何も無かった。エラー
							if (indexInfo.endIndex == indexInfo.startIndex) {
								return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
							}
							// チェック位置を再帰呼び出しチェックを行った最後のエレメント位置にする
							indexInfo.startIndex = indexInfo.endIndex;
							i = indexInfo.endIndex;
						} else {
							// elemがnullでない(=再帰呼び出しでエラーがあった)場合、elemを返す
							return elem;
						}
					}
					break;
				case COMMA:
					// この処理は関数を引数に呼び出されたか？
					if (opType == InvokerOpType.FUNCTION) {
						// 引数を含む関数の場合、パースした時点でhoge(1,2,3)をhoge(,1,2,3)と、
						// 最初の引数の前にカンマを1つ加えてカンマと値をセットにした形に変形してある。
						// このため、カンマと、それに続くElementをチェックする。

						// 後ろがnull、空、右括弧の場合NG
						if (afterElem == null || afterElem.getType() == ElementType.EMPTY ||
								(afterElem.getType() == ElementType.OPERATOR &&
									afterElem.getOperator() == Operator.RIGHT_PARENTHESIS)) {
							return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
						}
						// 後ろがカンマだったらNG
						if (afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.COMMA) {
							return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
						}
					} else {
						// カンマは関数のカッコの中にしか存在できない。NG
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}
					break;
				case RIGHT_PARENTHESIS:
					// この処理は関数あるいは左括弧を引数に呼び出されたか？
					if (opType == InvokerOpType.FUNCTION || opType == InvokerOpType.LEFT_PARENTHESIS) {
						// カッコ内の処理終了。OK。
						indexInfo.endIndex = i;
						return null;
					} else {
						return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
					}

				default:
					// 処理されないオペレータがあってはならない
					assert false: "処理されないオペレータ" + checkElem.getOperator().toString();

				}
				break;
			default:
				// 処理されていないタイプがあってはならない
				assert false: "処理されないタイプ" + checkElem.getType().toString();
			}
		}
		// opTypeはnull(=再帰呼び出しでない、最初の関数呼び出し)か？
		if (opType == null) {
			// 最後までチェックをパスした。OK。
			return null;
		} else {
			// 関数あるいは左括弧による再帰呼び出しの最中に式の右端に到達した…左括弧が足りない。NG。
			return Element.newElement(ElementType.ERROR, ErrorType.INVALID_FORMULA);
		}
	}


	/**
	 * 算術演算子の前後にあるエレメントが算術演算を行う上で正しい種類のものかチェックします。
	 * @param beforeElem 演算子の前(左辺)のエレメント
	 * @param afterElem 演算子の後ろ(右辺)のエレメント
	 * @return 算術演算可能なエレメントである場合true、そうでない場合false
	 */
	private static boolean isSuitableElementsOfArithmetic(Element beforeElem, Element afterElem) {
		return 	(
					beforeElem.getType() == ElementType.NUMBER ||
					beforeElem.getType() == ElementType.REFERENCE ||
					beforeElem.getType() == ElementType.FUNCTION ||
					beforeElem.getType() == ElementType.BOOLEAN ||
					(beforeElem.getType() == ElementType.OPERATOR && beforeElem.getOperator() == Operator.RIGHT_PARENTHESIS)
				) &&
				(
					afterElem.getType() == ElementType.NUMBER ||
					afterElem.getType() == ElementType.REFERENCE ||
					afterElem.getType() == ElementType.FUNCTION ||
					afterElem.getType() == ElementType.BOOLEAN ||
					(afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.LEFT_PARENTHESIS) ||
					(afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.UNARY_PLUS) ||
					(afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.UNARY_MINUS)
				);
	}

	/**
	 * 比較演算子の前後にあるエレメントが比較演算を行う上で正しい種類のものかチェックします。
	 * @param beforeElem 演算子の前(左辺)のエレメント
	 * @param afterElem 演算子の後ろ(右辺)のエレメント
	 * @return 比較演算可能なエレメントである場合true、そうでない場合false
	 */
	private static boolean isSuitableElementsOfComparison(Element beforeElem, Element afterElem) {
		return 	(
					beforeElem.getType() == ElementType.NUMBER ||
					beforeElem.getType() == ElementType.REFERENCE ||
					beforeElem.getType() == ElementType.FUNCTION ||
					beforeElem.getType() == ElementType.BOOLEAN ||
					(beforeElem.getType() == ElementType.OPERATOR && beforeElem.getOperator() == Operator.RIGHT_PARENTHESIS)
				) &&
				(
					afterElem.getType() == ElementType.NUMBER ||
					afterElem.getType() == ElementType.REFERENCE ||
					afterElem.getType() == ElementType.FUNCTION ||
					afterElem.getType() == ElementType.BOOLEAN ||
					(afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.LEFT_PARENTHESIS) ||
					(afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.UNARY_PLUS) ||
					(afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.UNARY_MINUS)
				);
	}

	/**
	 * 文字列演算子の前後にあるエレメントが文字列演算を行う上で正しい種類のものかチェックします。
	 * @param beforeElem 演算子の前(左辺)のエレメント
	 * @param afterElem 演算子の後ろ(右辺)のエレメント
	 * @return 文字列 演算可能なエレメントである場合true、そうでない場合false
	 */
	private static boolean isSuitableElementsOfString(Element beforeElem, Element afterElem) {
		return 	(
					beforeElem.getType() == ElementType.NUMBER ||
					beforeElem.getType() == ElementType.REFERENCE ||
					beforeElem.getType() == ElementType.FUNCTION ||
					beforeElem.getType() == ElementType.BOOLEAN ||
					beforeElem.getType() == ElementType.STRING ||
					(beforeElem.getType() == ElementType.OPERATOR && beforeElem.getOperator() == Operator.RIGHT_PARENTHESIS)
				) &&
				(
					afterElem.getType() == ElementType.NUMBER ||
					afterElem.getType() == ElementType.REFERENCE ||
					afterElem.getType() == ElementType.FUNCTION ||
					afterElem.getType() == ElementType.BOOLEAN ||
					afterElem.getType() == ElementType.STRING ||
					(afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.LEFT_PARENTHESIS) ||
					(afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.UNARY_PLUS) ||
					(afterElem.getType() == ElementType.OPERATOR && afterElem.getOperator() == Operator.UNARY_MINUS)
				);
	}

	/**
	 * Element配列の、指定されたインデックス位置の前のElementを返します。
	 * 指定されたインデックスが0以下である場合、nullを返します。
	 * @param infixElem Element配列
	 * @param index 現在注目しているインデックス位置
	 * @return 指定されたインデックス位置の1つ前のElement
	 */
	private static Element getBeforeElem(Element[] infixElem, int index) {
		if (index < 1) {
			return null;
		} else {
			return infixElem[index-1];
		}
	}

	/**
	 * Element配列の、指定されたインデックス位置の後ろのElementを返します。
	 * 指定されたインデックス位置が配列の最大要素番号以上の場合、nullを返します。
	 * @param infixElem Element配列
	 * @param index 現在注目しているインデックス位置
	 * @return 指定されたインデックス位置の1つ後ろのElement
	 */
	private static Element getAfterElem(Element[] infixElem, int index) {
		if (infixElem.length-1 <= index ) {
			return null;
		} else {
			return infixElem[index+1];
		}
	}


	/**
	 * 中置記法の計算式を逆ポーランド記法に変換する
	 * @param parsedTokens トークンごとに分割された中置記法の文字列配列
	 * @param mc MathContextオブジェクト
	 * @return 逆ポーランド記法の文字列配列
	 */
	static Element[] infixToRPN(Element[] parsedTokens, MathContext mc) {
		Element token;
		List<Element> result = new ArrayList<Element>();
		Stack<Element> stack = new Stack<Element>();

		// トークンがあるだけループ
		for (int i = 0; i < parsedTokens.length; i++) {

			// トークンを取り出す
			token = parsedTokens[i];

			// トークンのタイプ別に処理
			switch (token.getType()) {
			// トークンが数値、文字列、ブーリアン、セル参照、グループ参照だったら
			case NUMBER:
			case STRING:
			case BOOLEAN:
			case REFERENCE:
			case GROUP_REFERENCE:
			case TABLE_REFERENCE:
				// トークンを結果バッファに追加
				result.add(token);
				break;

			// トークンが関数あるいはオペレータだったら
			case FUNCTION:
			case OPERATOR:
				processOperator(token, stack, result);
				break;

			default:
				assert false:"処理されないトークンのタイプがあってはならない " + token.getType().toString();
			}
		}
		// スタックに残っている演算子を結果バッファに追加
		while (!stack.empty()) {
			// スタックにUSE_LAST_RVALUEが含まれる場合があるためこのメソッドを使う
			popAndAdd(stack, result);

		}
		// 処理結果をElement型の配列にして返す
		Element[] retStrArray = new Element[result.size()];
		retStrArray = result.toArray(retStrArray);
		return retStrArray;

	}


	/**
	 * 中置記法の計算式を逆ポーランド記法に変換する処理のうち、トークンが関数あるいはオペレータだった場合の処理
	 * @param token 処理するトークン
	 * @param stack 作業用スタック
	 * @param result 結果バッファ
	 */
	private static void processOperator(Element token, Stack<Element> stack, List<Element> result) {

		if (token.getType() == ElementType.FUNCTION) {
			// 関数の場合、無条件にスタックに積む
			stack.add(token);
			return;
		}

		// オペレータの場合、種類に応じて処理
		switch(token.getOperator()) {
		case LEFT_PARENTHESIS:
			// 左括弧の場合、無条件にスタックに積む
			stack.add(token);
			break;

		case RIGHT_PARENTHESIS:
			// 右括弧の場合
			processRightparenthesis(stack, result);
			break;

		case COMMA:
			// カンマの場合
			processComma(token, stack, result);
			break;

		default:
			// それ以外の場合、演算子、あるいは関数
			// 演算子スタックが空の場合、トークンをスタックに追加して終了
			if (stack.empty()) {
				stack.push(token);
				break;
			}

			Operator tokenOp = token.getOperator();

			// トークンが四則演算子、比較演算子、文字列演算子のいずれかの場合
			switch(tokenOp) {
			case PLUS:
			case MINUS:
			case TIMES:
			case DIVIDE:
			case POWER:
			case CONCATENATE:
			case LESS_THAN:
			case LESS_EQUAL:
			case EQUALS:
			case NOT_EQUALS:
			case GRATOR_THAN:
			case GRATER_EQUAL:

				Operator peekedOp = stack.peek().getOperator();

				// まず、スタック最上段のオペレータが単項演算子+または-である場合
				// スタックにある単項演算子+または-を結果バッファに追加する
				if (peekedOp == Operator.UNARY_PLUS ||
						peekedOp == Operator.UNARY_MINUS) {
					// スタックが空になるか、単項演算子+または-以外のオペレータが現れるまで繰り返す
					while (!stack.empty() &&
							(peekedOp == Operator.UNARY_PLUS || peekedOp == Operator.UNARY_MINUS)) {
						result.add(stack.pop());
						if (!stack.isEmpty()) {
							peekedOp = stack.peek().getOperator();
						}
					}
				}

				// 次に、スタック最上段の演算子の優先順位がトークンの演算子より高いか等しい場合
				boolean appendUseLastRValue = false;
				if (!stack.empty() &&
					(peekedOp.evalPriority(tokenOp) >= 0)) {
					// スタック最上段の演算子を結果バッファに追加
					// スタック最上段に演算子の優先順位が低いオペレータが現れるまで続ける
					do {
						// スタック最上段およびトークンが共に比較演算子である場合、1=2=3のような式である。
						// この場合2つ目の比較演算子(この処理におけるトークン側の比較演算子)は、最初の比較演算子の計算結果ではなく
						// 直前の計算で使用した右辺の値を使う必要がある。
						if (stack.peek().getOperator().isComparisonOperator() && tokenOp.isComparisonOperator()) {
							appendUseLastRValue = true;
						}
						// スタックにUSE_LAST_RVALUEが含まれる場合があるためこのメソッドを使う
						popAndAdd(stack, result);
					} while(!stack.empty() && stack.peek().getOperator().evalPriority(tokenOp) >= 0);
				}

				// トークンをスタックに追加
				// 必要に応じてUSE_LAST_RVALUEを先に追加する
				if (appendUseLastRValue) {
					stack.push(Element.newElement(ElementType.OPERATOR, Operator.USE_LAST_RVALUE));
				}
				stack.push(token);

				break;
			default:
				// そうでない場合、トークンをスタックに追加
				stack.push(token);
			}
		}

	}

	/** stackからElementを取り出し、resultに追加します。
	 * もしstackの上から2番目のオペレータUSE_LAST_RVALUEだった場合、これも取り出した上で、先にresultに追加します。
	 * @param stack 作業用スタック
	 * @param result 結果バッファ
	 */
	private static void popAndAdd(Stack<Element> stack, List<Element> result) {
		Element poppedElem = stack.pop();
		if (!stack.empty() && poppedElem.getType() == ElementType.OPERATOR && poppedElem.getOperator().isComparisonOperator()) {
			Element peekedElem = stack.peek();
			if (peekedElem.getType() == ElementType.OPERATOR && peekedElem.getOperator() == Operator.USE_LAST_RVALUE) {
				result.add(stack.pop());
			}
		}
		result.add(poppedElem);
	}

	/**
	 * オペレータ処理のうち、トークンが右括弧だった場合の処理
	 * @param stack 作業用スタック
	 * @param result 結果バッファ
	 */
	private static void processRightparenthesis (Stack<Element> stack, List<Element> result) {
		// 右括弧の場合、スタックにある左括弧あるいは関数までのオペレータを結果バッファに追加
		// 右括弧は捨てる
		while(true) {
			if (stack.size() == 0) {
				// 左右の括弧の数が合わない…エラー。checkInfixNotationメソッドでチェック済みのはず。
				assert false: "invalid parenthesis.";
			}

			// 取り出したのは左括弧、あるいは関数か？
			Element poppedElem = stack.pop();
			if (poppedElem.getType() == ElementType.FUNCTION) {
				// 関数の場合、それを結果バッファに追加してループから抜ける
				result.add(poppedElem);
				break;
			} else if (poppedElem.getOperator() == Operator.LEFT_PARENTHESIS) {
				// 左括弧の場合、それを捨ててループから抜ける
				break;
			} else {
				// それ以外のオペレータの場合、結果バッファに追加してループを継続する
				result.add(poppedElem);
			}
		}

	}

	/**
	 * オペレータ処理のうち、トークンがカンマだった場合の処理
	 * @param token トークン
	 * @param stack 作業用スタック
	 * @param result 結果バッファ
	 */
	private static void processComma(Element token, Stack<Element> stack, List<Element> result) {
		// カンマの場合、スタックにあるカンマ又は関数までのオペレータを結果バッファに追加
		// スタックにあったカンマ又は関数はそのまま残しておき、さらにトークンのカンマをスタックに積む
		while(true) {
			if (stack.empty()) {
				// 不正な位置にカンマがあった…エラー。checkInfixNotationメソッドでチェック済みのはず。
				assert false: "invalid COMMA.";
			}

			// スタックにあるのは関数又はカンマか ？
			Element peekedElem = stack.peek();
			if (peekedElem.getType() == ElementType.FUNCTION || peekedElem.getOperator() == Operator.COMMA) {
				// そうである場合、トークン(カンマ)をスタックに積む
				stack.push(token);
				break;
			} else {
				// そうでない場合、スタック最上段の要素を結果バッファに追加
				result.add(stack.pop());
			}
		}

	}
}
