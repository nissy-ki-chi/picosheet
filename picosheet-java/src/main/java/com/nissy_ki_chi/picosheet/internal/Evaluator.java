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
import java.math.MathContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import com.nissy_ki_chi.picosheet.Argument;
import com.nissy_ki_chi.picosheet.FunctionContext;
import com.nissy_ki_chi.picosheet.FunctionSpec;
import com.nissy_ki_chi.picosheet.ParameterKind;
import com.nissy_ki_chi.picosheet.Value;

/**
 * 式の木(Expr)を計算して値(Value)を返します(DESIGN.md 3.8)。<br>
 * ほかのセルは計算しません。参照先の値は、渡された ReferenceLookup から得ます。
 * セルの状態を知らず、副作用を持たないので、同じ式と同じ参照先の値からは、いつも同じ値を返します。<br>
 * 計算した結果のエラーは、例外ではなく Value.Error として返します。
 * ReferenceLookup が投げた例外は、そのまま呼び出し側に伝わります。<br>
 * 型の変換と比較の決まりは Excel に合わせます(DESIGN.md 1.2)。
 *
 * @author yusuke nishikawa
 *
 */
public final class Evaluator {

	/**
	 * 参照から値を得る口です。<br>
	 * 参照の名前を解決し、参照先のセルの値を返します。範囲(テーブル・グループ)は、その時点の値の写しにします(DESIGN.md 2.6)。
	 * 参照先が見つからない場合は、Value.Error(INVALID_REFERENCE) を返します(範囲の場合は、それを Argument.Single に包みます)。
	 */
	public interface ReferenceLookup {

		/**
		 * セル1つの値を返します。
		 */
		Value valueOf(Expr.Reference reference);

		/**
		 * テーブルの範囲の値を返します。Argument.Area か、見つからなければエラーの Argument.Single を返します。
		 */
		Argument areaOf(Expr.TableReference table);

		/**
		 * グループの値を返します。Argument.Bag か、見つからなければエラーの Argument.Single を返します。
		 */
		Argument bagOf(Expr.GroupReference group);

		/**
		 * 削除されたセルへの参照(#REF!)を計算したことを知らせます。値はいつも参照のエラーなので、返すものはありません。
		 */
		default void deletedRead(Expr.Literal deleted) {
		}
	}

	/**
	 * 関数に渡す計算の設定です。
	 */
	private record Context(MathContext mathContext) implements FunctionContext {
	}

	static final Value.Numeric ZERO = new Value.Numeric(BigDecimal.ZERO);
	static final Value.Numeric ONE = new Value.Numeric(BigDecimal.ONE);
	static final Value.Error WRONG_VALUE = new Value.Error(ErrorKind.WRONG_VALUE);
	static final Value.Error DIVIDE_BY_ZERO = new Value.Error(ErrorKind.DIVIDE_BY_ZERO);
	static final Value.Error INVALID_NUMBER = new Value.Error(ErrorKind.INVALID_NUMBER);
	private static final Value.Error RANGE_OUTSIDE_FUNCTION = new Value.Error(ErrorKind.WRONG_VALUE,
			"A range can be used only as a function argument");
	private static final Value.Error DATE_TIME_AS_NUMBER = new Value.Error(ErrorKind.WRONG_VALUE,
			"A date-time cannot be used as a number");
	private static final Value.Error WRONG_DATE_TIME_OPERATION = new Value.Error(ErrorKind.WRONG_VALUE,
			"Only date-time + number, date-time - number and date-time - date-time are allowed");

	private final MathContext _mc;
	private final ReferenceLookup _lookup;
	private final FunctionTable _functions;
	private final Context _context;

	/**
	 * @param mc 計算に使う MathContext
	 * @param lookup 参照から値を得る口
	 * @param functions 関数の一覧
	 */
	public Evaluator(MathContext mc, ReferenceLookup lookup, FunctionTable functions) {
		this._mc = Objects.requireNonNull(mc, "MathContext cannot be null");
		this._lookup = Objects.requireNonNull(lookup, "Lookup cannot be null");
		this._functions = Objects.requireNonNull(functions, "Functions cannot be null");
		this._context = new Context(mc);
	}

	/**
	 * 式の木を計算します。
	 * @param expr 式の木
	 * @return 計算した結果
	 */
	public Value evaluate(Expr expr) {
		Value result = limit(expr, evaluateNode(expr));
		// この節で起きたエラーに、位置を入れる(DESIGN.md 3.14)。
		// 内側の節から先に戻ってくるので、位置はエラーを作ったいちばん内側の節になる。
		// ほかのセルから伝わったエラー(元のセルが入っている)は変えない
		if (result instanceof Value.Error error && error.origin() == null && error.position() < 0) {
			return new Value.Error(error.kind(), null, error.message(), expr.position());
		}
		return result;
	}

	/**
	 * 計算した値の大きさを制限します(DESIGN.md 3.24)。<br>
	 * セルに入れた長い文字列をそのまま参照するだけなら、制限しません。
	 */
	private Value limit(Expr expr, Value value) {
		return switch (value) {
			case Value.Numeric numeric -> Limits.limit(numeric, _mc);
			case Value.Text(String text) when text.length() > Limits.MAX_TEXT_LENGTH
					&& expr instanceof Expr.Function -> Limits.TEXT_TOO_LONG;
			default -> value;
		};
	}

	private Value evaluateNode(Expr expr) {
		return switch (expr) {
			case Expr.Literal literal -> {
				if (literal.value() instanceof Value.Error) {
					_lookup.deletedRead(literal);
				}
				yield literal.value();
			}
			case Expr.Reference reference -> Objects.requireNonNull(_lookup.valueOf(reference),
					"Lookup returned null: " + reference.reference());
			case Expr.Unary unary -> evaluateUnary(unary);
			case Expr.Binary binary -> evaluateBinary(binary);
			case Expr.Function function -> evaluateFunction(function);
			// 範囲は関数の引数でしか使えない(FormulaParser も、それ以外の位置では受け付けない)
			case Expr.GroupReference group -> RANGE_OUTSIDE_FUNCTION;
			case Expr.TableReference table -> RANGE_OUTSIDE_FUNCTION;
		};
	}

	/**
	 * 関数を計算します(DESIGN.md 2.6)。<br>
	 * 関数が RuntimeException を投げたり null を返したりしたら、#VALUE! にします(DESIGN.md 3.14)。
	 * 引数を計算する中で ReferenceLookup が投げた例外は、関数の外へそのまま伝えます。
	 */
	private Value evaluateFunction(Expr.Function function) {
		String name = function.functionName();
		FunctionTable.Entry entry = _functions.find(name);
		if (entry == null) {
			return new Value.Error(ErrorKind.UNRECOGNIZED_NAME, "Unknown function: " + name);
		}
		return switch (entry) {
			case FunctionTable.Lazy lazy -> callLazy(name, lazy, function.arguments());
			case FunctionTable.Eager eager -> callEager(function, eager);
		};
	}

	/**
	 * 遅延評価の関数を呼びます。
	 */
	private Value callLazy(String name, FunctionTable.Lazy lazy, List<Expr> exprs) {
		Value result;
		try {
			result = lazy.function().apply(lazyArguments(exprs));
		} catch (LookupSignal signal) {
			throw signal.getCause();
		} catch (RuntimeException e) {
			return functionFailed(name, e);
		}
		return result != null ? result : functionReturnedNull(name);
	}

	private static Value.Error functionFailed(String name, RuntimeException e) {
		return new Value.Error(ErrorKind.WRONG_VALUE, "Function " + name + " threw " + e);
	}

	private static Value.Error functionReturnedNull(String name) {
		return new Value.Error(ErrorKind.WRONG_VALUE, "Function " + name + " returned null");
	}

	/**
	 * 遅延評価の関数の引数を計算する中で、ReferenceLookup などが投げた例外を包みます。<br>
	 * 関数の中で起きた例外と区別して、関数の外へそのまま伝えるために使います。
	 */
	private static final class LookupSignal extends RuntimeException {
		private static final long serialVersionUID = 1L;

		LookupSignal(RuntimeException cause) {
			super(cause);
		}

		@Override
		public synchronized RuntimeException getCause() {
			return (RuntimeException) super.getCause();
		}
	}

	/**
	 * ふつうの関数を呼びます。<br>
	 * 引数の数と種類を確かめ、引数を計算し、エラーを受け取らない関数なら引数のエラーを確かめてから呼びます。
	 */
	private Value callEager(Expr.Function function, FunctionTable.Eager eager) {
		FunctionSpec spec = eager.spec();
		List<Expr> exprs = function.arguments();
		String name = function.functionName();
		if (!spec.acceptsCount(exprs.size())) {
			return new Value.Error(ErrorKind.WRONG_VALUE, "Wrong number of arguments for " + name + ": " + exprs.size());
		}
		// 種類は式の形だけで決まるので、引数を計算する前に確かめる
		for (int i = 0; i < exprs.size(); i++) {
			if (!fits(spec.kindAt(i), exprs.get(i))) {
				// 位置は、合わない引数の位置にする
				return new Value.Error(ErrorKind.WRONG_VALUE, null,
						"Argument " + (i + 1) + " of " + name + " must be " + describe(spec.kindAt(i)), exprs.get(i).position());
			}
		}
		List<Argument> args = new ArrayList<>(exprs.size());
		for (int i = 0; i < exprs.size(); i++) {
			args.add(toArgument(spec.kindAt(i), exprs.get(i)));
		}
		for (int i = 0; i < args.size(); i++) {
			Value error = firstError(args.get(i));
			if (error == null) {
				continue;
			}
			// 見つからない範囲は、範囲の代わりに値1つになるので、エラーを受け取る関数にも渡さない
			if (!spec.acceptsErrors() || (args.get(i) instanceof Argument.Single && !spec.kindAt(i).acceptsSingle())) {
				return error;
			}
		}
		Value result;
		try {
			result = eager.function().apply(Collections.unmodifiableList(args), _context);
		} catch (RuntimeException e) {
			return functionFailed(name, e);
		}
		return result != null ? result : functionReturnedNull(name);
	}

	/**
	 * 引数の種類を、エラーの理由に書く形で返します。
	 */
	private static String describe(ParameterKind kind) {
		return switch (kind) {
			case VALUE -> "a value, not a range";
			case AREA -> "a table range or a cell";
			case RANGE -> "a range or a cell";
			case ANY -> "a value or a range";
		};
	}

	/**
	 * 引数の式が、その位置の種類に合うかを返します。<br>
	 * 範囲を受け付ける位置にはセル1つの参照も書けます。値の位置に範囲は書けず、テーブルの範囲の位置にグループや値は書けません。
	 */
	private static boolean fits(ParameterKind kind, Expr expr) {
		return switch (expr) {
			case Expr.TableReference table -> kind != ParameterKind.VALUE;
			case Expr.GroupReference group -> kind.acceptsBag();
			case Expr.Reference reference -> true;
			// 削除されたセルへの参照(#REF!)。元は範囲だったかもしれないので、どの位置でも参照のエラーとして扱う
			case Expr.Literal(Value.Error error, int position) -> true;
			default -> kind.acceptsSingle();
		};
	}

	/**
	 * 引数の式を計算して、関数に渡す引数にします。種類が合うことを先に確かめてください。
	 */
	private Argument toArgument(ParameterKind kind, Expr expr) {
		return switch (expr) {
			case Expr.TableReference table -> placeError(Objects.requireNonNull(_lookup.areaOf(table),
					"Lookup returned null: " + table.tableReference()), table);
			case Expr.GroupReference group -> placeError(Objects.requireNonNull(_lookup.bagOf(group),
					"Lookup returned null: " + group.groupReference()), group);
			// 範囲を受け付ける位置のセル1つの参照は、1行1列の範囲にする(Excel と同じく、SUM(A1) の A1 の論理値は数えない)
			case Expr.Reference reference when kind != ParameterKind.VALUE -> ValueArea.of(evaluate(reference));
			default -> new Argument.Single(evaluate(expr));
		};
	}

	/**
	 * 範囲が見つからずにエラー1つになった引数に、範囲の参照の位置を入れます(DESIGN.md 3.14)。
	 */
	private static Argument placeError(Argument arg, Expr expr) {
		if (arg instanceof Argument.Single(Value.Error error) && error.origin() == null && error.position() < 0) {
			return new Argument.Single(new Value.Error(error.kind(), null, error.message(), expr.position()));
		}
		return arg;
	}

	/**
	 * 引数の中の最初のエラーを返します。範囲の中は行ごとの順に見ます(DESIGN.md 2.6)。エラーがなければ null を返します。
	 */
	private static Value firstError(Argument arg) {
		for (Value value : valuesOf(arg)) {
			if (value instanceof Value.Error) {
				return value;
			}
		}
		return null;
	}

	/**
	 * 引数の値を返します。テーブルの範囲は行ごとの順(左から右、上から下)、グループの順序は決まっていません。
	 */
	static Iterable<Value> valuesOf(Argument arg) {
		return switch (arg) {
			case Argument.Single(Value value) -> List.of(value);
			case Argument.Bag bag -> bag.values();
			case Argument.Area area -> {
				List<Value> values = new ArrayList<>(area.rows() * area.columns());
				for (int row = 1; row <= area.rows(); row++) {
					for (int column = 1; column <= area.columns(); column++) {
						values.add(area.get(row, column));
					}
				}
				yield values;
			}
		};
	}

	/**
	 * 遅延評価の関数に渡す、計算する前の引数を作ります。
	 */
	private LazyFunction.Arguments lazyArguments(List<Expr> exprs) {
		return new LazyFunction.Arguments() {
			@Override
			public int size() {
				return exprs.size();
			}

			@Override
			public Value evaluate(int index) {
				Expr expr = exprs.get(index);
				try {
					return Evaluator.this.evaluate(expr);
				} catch (RuntimeException e) {
					// 参照先がまだ計算されていないことなどを知らせる例外は、関数の中の例外と区別して外へ伝える
					throw new LookupSignal(e);
				}
			}
		};
	}

	/**
	 * 単項演算を計算します。
	 */
	private Value evaluateUnary(Expr.Unary unary) {
		Value operand = evaluate(unary.operand());
		if (operand instanceof Value.Error) {
			return operand;
		}
		return switch (unary.operatorType()) {
			// Excel の単項の + は何もしない(=+"a" は "a")
			case PLUS -> operand;
			case NEGATE -> {
				Value number = toNumeric(operand);
				if (!(number instanceof Value.Numeric(BigDecimal value))) {
					yield number;
				}
				yield new Value.Numeric(value.negate());
			}
			case PERCENT -> {
				Value number = toNumeric(operand);
				if (!(number instanceof Value.Numeric(BigDecimal value))) {
					yield number;
				}
				yield new Value.Numeric(value.movePointLeft(2));
			}
		};
	}

	/**
	 * 二項演算を計算します。<br>
	 * 左の被演算子がエラーなら、右の被演算子は計算せずに、左のエラーを返します。
	 * 両方がエラーでも、左のエラーを返すことになります(Excel と同じ)。
	 */
	private Value evaluateBinary(Expr.Binary binary) {
		Value left = evaluate(binary.leftOperand());
		if (left instanceof Value.Error) {
			return left;
		}
		Value right = evaluate(binary.rightOperand());
		if (right instanceof Value.Error) {
			return right;
		}
		return switch (binary.operatorType()) {
			case PLUS, MINUS, TIMES, DIVIDE, POWER -> arithmetic(binary.operatorType(), left, right);
			case CONCATENATE -> concatenate(left, right);
			case LESS_THAN, LESS_EQUAL, EQUALS, NOT_EQUALS, GREATER_EQUAL, GREATER_THAN ->
					comparison(binary.operatorType(), left, right);
		};
	}

	/**
	 * 算術演算を計算します。
	 */
	private Value arithmetic(Expr.Binary.BinaryOperatorType operatorType, Value left, Value right) {
		if (left instanceof Value.DateTime || right instanceof Value.DateTime) {
			return dateTimeArithmetic(operatorType, left, right);
		}
		Value leftNumber = toNumeric(left);
		if (!(leftNumber instanceof Value.Numeric(BigDecimal l))) {
			return leftNumber;
		}
		Value rightNumber = toNumeric(right);
		if (!(rightNumber instanceof Value.Numeric(BigDecimal r))) {
			return rightNumber;
		}
		try {
			return switch (operatorType) {
				case PLUS -> new Value.Numeric(l.add(r, _mc));
				case MINUS -> new Value.Numeric(l.subtract(r, _mc));
				case TIMES -> new Value.Numeric(l.multiply(r, _mc));
				case DIVIDE -> r.signum() == 0 ? DIVIDE_BY_ZERO : new Value.Numeric(l.divide(r, _mc));
				case POWER -> power(l, r);
				default -> throw new AssertionError("Not an arithmetic operator: " + operatorType);
			};
		} catch (ArithmeticException e) {
			// MathContext の精度が0(無制限)で割り切れない場合や、べき乗の結果が実数にならない・大きすぎる場合
			return INVALID_NUMBER;
		}
	}

	/**
	 * 日時を含む算術演算を計算します(DESIGN.md 3.12)。<br>
	 * 日時 ± 数値と 数値 + 日時 は日時(数値は日数)、日時 - 日時 は日数になります。
	 * ほかの演算(日時 + 日時、数値 - 日時、* / ^)は #VALUE! です。
	 */
	private Value dateTimeArithmetic(Expr.Binary.BinaryOperatorType operatorType, Value left, Value right) {
		try {
			return switch (operatorType) {
				case PLUS -> switch (left) {
					case Value.DateTime(LocalDateTime l) when !(right instanceof Value.DateTime) -> plusDays(l, right, false);
					case Value.DateTime l -> WRONG_DATE_TIME_OPERATION;
					default -> plusDays(((Value.DateTime) right).value(), left, false);
				};
				case MINUS -> switch (left) {
					case Value.DateTime(LocalDateTime l) when right instanceof Value.DateTime(LocalDateTime r) ->
							new Value.Numeric(DateTimes.daysBetween(l, r, _mc));
					case Value.DateTime(LocalDateTime l) -> plusDays(l, right, true);
					default -> WRONG_DATE_TIME_OPERATION;
				};
				default -> WRONG_DATE_TIME_OPERATION;
			};
		} catch (ArithmeticException e) {
			// MathContext の精度が0(無制限)で、日数が割り切れない場合
			return INVALID_NUMBER;
		}
	}

	/**
	 * 日時に、数値に変換した値を日数として足します(subtract なら引きます)。
	 */
	private static Value plusDays(LocalDateTime dateTime, Value days, boolean subtract) {
		Value number = toNumeric(days);
		if (!(number instanceof Value.Numeric(BigDecimal n))) {
			return number;
		}
		return DateTimes.plusDays(dateTime, subtract ? n.negate() : n);
	}

	/**
	 * べき乗を計算します(DESIGN.md 3.23)。<br>
	 * 結果が実数にならない場合などの ArithmeticException は、呼び出し側で #NUM! にします。
	 */
	private Value power(BigDecimal base, BigDecimal exponent) {
		if (base.signum() == 0) {
			// Excel では 0^0 は #NUM!、0 の負の数乗は #DIV/0!
			return switch (exponent.signum()) {
				case 0 -> INVALID_NUMBER;
				case -1 -> DIVIDE_BY_ZERO;
				default -> new Value.Numeric(BigDecimal.ZERO);
			};
		}
		return new Value.Numeric(Powers.power(base, exponent, _mc));
	}

	/**
	 * 文字列結合を計算します。
	 */
	private static Value concatenate(Value left, Value right) {
		Value leftText = toText(left);
		if (!(leftText instanceof Value.Text(String l))) {
			return leftText;
		}
		Value rightText = toText(right);
		if (!(rightText instanceof Value.Text(String r))) {
			return rightText;
		}
		// つなぐ前に確かめる
		if ((long) l.length() + r.length() > Limits.MAX_TEXT_LENGTH) {
			return Limits.TEXT_TOO_LONG;
		}
		return new Value.Text(l + r);
	}

	/**
	 * 比較演算を計算します。<br>
	 * Excel と同じく、種類の違う値は 数値 < 文字列 < 論理値 の順に比べます。日時は数値の位置に入れます。
	 * 空は、相手の種類の 0、""、FALSE として比べ、日時とは、どの日時よりも小さい値として比べます。
	 * 文字列は大文字と小文字を区別しません。日時と数値の比較は #VALUE! です(DESIGN.md 3.12)。
	 */
	private static Value comparison(Expr.Binary.BinaryOperatorType operatorType, Value left, Value right) {
		if ((left instanceof Value.DateTime && right instanceof Value.Numeric)
				|| (left instanceof Value.Numeric && right instanceof Value.DateTime)) {
			return new Value.Error(ErrorKind.WRONG_VALUE, "A date-time cannot be compared with a number");
		}
		int c = compare(left, right);
		boolean result = switch (operatorType) {
			case LESS_THAN -> c < 0;
			case LESS_EQUAL -> c <= 0;
			case EQUALS -> c == 0;
			case NOT_EQUALS -> c != 0;
			case GREATER_EQUAL -> c >= 0;
			case GREATER_THAN -> c > 0;
			default -> throw new AssertionError("Not a comparison operator: " + operatorType);
		};
		return new Value.Bool(result);
	}

	/**
	 * 2つの値を比べます。エラーと、日時と数値の組は渡されない前提です。
	 */
	static int compare(Value left, Value right) {
		if (left instanceof Value.Empty && right instanceof Value.Empty) {
			return 0;
		}
		// 空は、どの日時よりも小さい(Excel で空を0として比べた結果と同じ)
		if (left instanceof Value.Empty && right instanceof Value.DateTime) {
			return -1;
		}
		if (left instanceof Value.DateTime && right instanceof Value.Empty) {
			return 1;
		}
		if (left instanceof Value.Empty) {
			left = emptyAs(right);
		}
		if (right instanceof Value.Empty) {
			right = emptyAs(left);
		}
		int leftRank = rank(left);
		int rightRank = rank(right);
		if (leftRank != rightRank) {
			return Integer.compare(leftRank, rightRank);
		}
		return switch (left) {
			case Value.Numeric(BigDecimal l) -> l.compareTo(((Value.Numeric) right).value());
			case Value.Text(String l) -> l.compareToIgnoreCase(((Value.Text) right).value());
			case Value.Bool(Boolean l) -> l.compareTo(((Value.Bool) right).value());
			case Value.DateTime(LocalDateTime l) -> l.compareTo(((Value.DateTime) right).value());
			default -> throw new AssertionError("Unexpected value: " + left);
		};
	}

	/**
	 * 比べる相手の種類に合わせて、空を置き換える値を返します。
	 */
	private static Value emptyAs(Value other) {
		return switch (other) {
			case Value.Numeric n -> ZERO;
			case Value.Text t -> new Value.Text("");
			case Value.Bool b -> new Value.Bool(false);
			default -> throw new AssertionError("Unexpected value: " + other);
		};
	}

	/**
	 * 種類の違う値を比べるときの順番です(数値 < 文字列 < 論理値)。日時は数値と同じ順番です。
	 */
	private static int rank(Value value) {
		return switch (value) {
			case Value.Numeric n -> 0;
			case Value.DateTime d -> 0;
			case Value.Text t -> 1;
			case Value.Bool b -> 2;
			default -> throw new AssertionError("Unexpected value: " + value);
		};
	}

	/**
	 * 値を数値に変換します。変換できなければ Value.Error を返します。<br>
	 * 空は0、論理値は1か0、文字列は数値として読めれば数値にします(Excel と同じく ="1"+1 は 2)。
	 */
	static Value toNumeric(Value value) {
		return switch (value) {
			case Value.Numeric numeric -> numeric;
			case Value.Empty empty -> ZERO;
			case Value.Bool(Boolean b) -> b ? ONE : ZERO;
			case Value.Text(String text) -> parseNumber(text);
			// 日時は数値として扱わない(DESIGN.md 3.12)
			case Value.DateTime dateTime -> DATE_TIME_AS_NUMBER;
			case Value.Error error -> error;
		};
	}

	static Value parseNumber(String text) {
		if (text.length() > Limits.MAX_TEXT_LENGTH) {
			return Limits.TEXT_TOO_LONG;
		}
		try {
			// "1e999999999" のように、短くても巨大な数値を表せる
			return Limits.limit(new Value.Numeric(new BigDecimal(text.strip())), MathContext.DECIMAL64);
		} catch (NumberFormatException e) {
			return new Value.Error(ErrorKind.WRONG_VALUE, "Cannot read \"" + text + "\" as a number");
		}
	}

	/**
	 * 値を文字列に変換します。変換できなければ Value.Error を返します。<br>
	 * 数値は指数表記を使わず、末尾の0を付けません(1.50 は "1.5")。論理値は "TRUE" か "FALSE" にします。
	 * 日時は 2026-05-10T00:00:00.000 の形にします(DESIGN.md 3.12)。
	 */
	static Value toText(Value value) {
		return switch (value) {
			case Value.Text text -> text;
			case Value.Empty empty -> new Value.Text("");
			case Value.Numeric(BigDecimal number) -> new Value.Text(number.stripTrailingZeros().toPlainString());
			case Value.Bool(Boolean b) -> new Value.Text(b ? "TRUE" : "FALSE");
			case Value.DateTime(LocalDateTime dateTime) -> new Value.Text(DateTimes.format(dateTime));
			case Value.Error error -> error;
		};
	}


	/**
	 * 値を論理値に変換します。変換できなければ Value.Error を返します。<br>
	 * 空は FALSE、数値は0以外なら TRUE、文字列は "TRUE" か "FALSE"(大文字と小文字は区別しない)なら論理値にします(Excel の IF と同じ)。
	 */
	static Value toBool(Value value) {
		return switch (value) {
			case Value.Bool bool -> bool;
			case Value.Empty empty -> new Value.Bool(false);
			case Value.Numeric(BigDecimal number) -> new Value.Bool(number.signum() != 0);
			case Value.Text(String text) when text.equalsIgnoreCase("TRUE") -> new Value.Bool(true);
			case Value.Text(String text) when text.equalsIgnoreCase("FALSE") -> new Value.Bool(false);
			case Value.Text(String text) -> new Value.Error(ErrorKind.WRONG_VALUE, "Cannot read \"" + text + "\" as TRUE or FALSE");
			// 日時は論理値にしない(DESIGN.md 3.12)
			case Value.DateTime dateTime -> new Value.Error(ErrorKind.WRONG_VALUE, "A date-time cannot be used as TRUE or FALSE");
			case Value.Error error -> error;
		};
	}

}
