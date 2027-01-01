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
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Iterator;
import java.util.List;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

import com.nissy_ki_chi.picosheet.Argument;
import com.nissy_ki_chi.picosheet.FunctionContext;
import com.nissy_ki_chi.picosheet.FunctionSpec;
import com.nissy_ki_chi.picosheet.ParameterKind;
import com.nissy_ki_chi.picosheet.SheetFunction;
import com.nissy_ki_chi.picosheet.Value;

/**
 * 組み込みの関数です(DESIGN.md 2.6)。<br>
 * 引数の変換やエラーの扱いは Excel に合わせます(DESIGN.md 1.2)。
 */
final class BuiltinFunctions {

	/**
	 * 円周率です。MathContext の精度に合わせて丸めて使います。
	 */
	static final BigDecimal PI_VALUE = new BigDecimal(
			"3.14159265358979323846264338327950288419716939937510582097494459230781640628620899862803482534211706798");

	private static final BigDecimal HALF_TURN_DEGREES = BigDecimal.valueOf(180);

	/**
	 * 扱える最も大きい位(10 の 308 乗)です。Excel の数値の上限に合わせます。
	 */
	private static final int MAX_EXPONENT = 308;

	/**
	 * 日付の関数が受け取る月数と日数の上限です。扱える日時の範囲(1万年)の日数より大きくします。
	 */
	private static final BigDecimal MAX_DATE_AMOUNT = BigDecimal.valueOf(10_000_000);

	private static final Value.Error DATE_TIME_NEEDED = new Value.Error(Value.ErrorKind.WRONG_VALUE,
			"A date-time is needed");

	private static final Value.Error MIXED_WITH_DATE_TIME = new Value.Error(Value.ErrorKind.WRONG_VALUE,
			"Numbers and date-times cannot be compared");

	private BuiltinFunctions() {
	}

	static void registerTo(FunctionTable registry) {
		FunctionSpec values = FunctionSpec.of(ParameterKind.ANY).withRepeated(ParameterKind.ANY);
		FunctionSpec oneValue = FunctionSpec.of(ParameterKind.VALUE);
		FunctionSpec twoValues = FunctionSpec.of(ParameterKind.VALUE, ParameterKind.VALUE);
		FunctionSpec oneValueOrError = oneValue.acceptingErrors();

		// 集計
		register(registry, "SUM", values, BuiltinFunctions::sum);
		register(registry, "AVERAGE", values, BuiltinFunctions::average);
		register(registry, "MAX", values, (args, context) -> extreme(args, context, 1));
		register(registry, "MIN", values, (args, context) -> extreme(args, context, -1));
		register(registry, "COUNT", values.acceptingErrors(), BuiltinFunctions::count);
		register(registry, "COUNTA", values.acceptingErrors(), BuiltinFunctions::countA);
		register(registry, "SUMIF", FunctionSpec.of(ParameterKind.RANGE, ParameterKind.VALUE)
				.withOptional(ParameterKind.AREA).acceptingErrors(), BuiltinFunctions::sumIf);
		register(registry, "COUNTIF", FunctionSpec.of(ParameterKind.RANGE, ParameterKind.VALUE)
				.acceptingErrors(), BuiltinFunctions::countIf);

		// 検索
		register(registry, "VLOOKUP", FunctionSpec.of(ParameterKind.VALUE, ParameterKind.AREA, ParameterKind.VALUE)
				.withOptional(ParameterKind.VALUE).acceptingErrors(), LookupFunctions::vlookup);
		register(registry, "MATCH", FunctionSpec.of(ParameterKind.VALUE, ParameterKind.AREA)
				.withOptional(ParameterKind.VALUE).acceptingErrors(), LookupFunctions::match);
		register(registry, "INDEX", FunctionSpec.of(ParameterKind.AREA, ParameterKind.VALUE)
				.withOptional(ParameterKind.VALUE).acceptingErrors(), LookupFunctions::index);

		// 数値
		register(registry, "ABS", oneValue, unary(BigDecimal::abs));
		register(registry, "INT", oneValue, unary(n -> n.setScale(0, RoundingMode.FLOOR)));
		register(registry, "ROUND", twoValues, rounding(RoundingMode.HALF_UP));
		register(registry, "ROUNDUP", twoValues, rounding(RoundingMode.UP));
		register(registry, "ROUNDDOWN", twoValues, rounding(RoundingMode.DOWN));
		register(registry, "MOD", twoValues, BuiltinFunctions::mod);
		register(registry, "SQRT", oneValue, BuiltinFunctions::sqrt);
		register(registry, "PI", FunctionSpec.of(), (args, context) -> new Value.Numeric(PI_VALUE.round(context.mathContext())));
		register(registry, "RADIANS", oneValue, BuiltinFunctions::radians);
		register(registry, "DEGREES", oneValue, BuiltinFunctions::degrees);
		register(registry, "SIN", oneValue, viaDouble(Math::sin));
		register(registry, "COS", oneValue, viaDouble(Math::cos));
		register(registry, "TAN", oneValue, viaDouble(Math::tan));

		// 日時
		register(registry, "DATE", FunctionSpec.of(ParameterKind.VALUE, ParameterKind.VALUE, ParameterKind.VALUE),
				BuiltinFunctions::date);
		register(registry, "YEAR", oneValue, datePart(LocalDateTime::getYear));
		register(registry, "MONTH", oneValue, datePart(LocalDateTime::getMonthValue));
		register(registry, "DAY", oneValue, datePart(LocalDateTime::getDayOfMonth));
		register(registry, "EDATE", twoValues, (args, context) -> addMonths(args, false));
		register(registry, "EOMONTH", twoValues, (args, context) -> addMonths(args, true));

		// 判定
		register(registry, "ISBLANK", oneValueOrError, test(value -> value instanceof Value.Empty));
		register(registry, "ISERROR", oneValueOrError, test(value -> value instanceof Value.Error));
		// 日時も TRUE にする(Excel と同じ。日時だけを調べるのは ISDATE)
		register(registry, "ISNUMBER", oneValueOrError,
				test(value -> value instanceof Value.Numeric || value instanceof Value.DateTime));
		register(registry, "ISDATE", oneValueOrError, test(value -> value instanceof Value.DateTime));
		// Excel にない関数。ISDATE と同じく、EXCEL_COMPATIBILITY.md 1.5 の条件に合うものだけを足す
		register(registry, "ERROR", oneValue, BuiltinFunctions::error);

		// 論理
		register(registry, "AND", values, (args, context) -> logical(args, true));
		register(registry, "OR", values, (args, context) -> logical(args, false));
		register(registry, "NOT", oneValue, BuiltinFunctions::not);
		registry.registerLazy("IF", BuiltinFunctions::ifFunction);
		registry.registerLazy("IFERROR", args -> ifErrorFunction(args, false));
		registry.registerLazy("IFNA", args -> ifErrorFunction(args, true));
		registry.registerLazy("CHOOSE", BuiltinFunctions::choose);
	}

	/**
	 * 計算で ArithmeticException が起きたら #NUM! にして登録します。<br>
	 * MathContext の精度が0(無制限)で割り切れない場合などに起きます(演算子の計算と同じ)。
	 */
	private static void register(FunctionTable registry, String name, FunctionSpec spec, SheetFunction function) {
		registry.register(name, spec, (args, context) -> {
			try {
				return function.apply(args, context);
			} catch (ArithmeticException e) {
				return Evaluator.INVALID_NUMBER;
			}
		});
	}

	/**
	 * ERROR: 引数を説明にしたエラーを返します(DESIGN.md 3.29)。位置と元のセルは、計算する側が補います。
	 */
	private static Value error(List<Argument> args, FunctionContext context) {
		if (!(Evaluator.toText(((Argument.Single) args.get(0)).value()) instanceof Value.Text(String message))) {
			throw new AssertionError("Arguments must not be errors");
		}
		if (message.length() > Limits.MAX_TEXT_LENGTH) {
			return Limits.TEXT_TOO_LONG;
		}
		// 空の説明では何も伝わらないので、決まった文にする
		return new Value.Error(Value.ErrorKind.USER_ERROR, message.isEmpty() ? null : message);
	}

	/**
	 * 値の位置の引数を数値に変換します。変換できなければ Value.Error を返します。
	 */
	private static Value numberAt(List<Argument> args, int index) {
		return Evaluator.toNumeric(((Argument.Single) args.get(index)).value());
	}

	/**
	 * 数値を1つ取り、数値を返す関数を作ります。結果は MathContext で丸めます。
	 */
	private static SheetFunction unary(UnaryOperator<BigDecimal> operator) {
		return (args, context) -> {
			Value number = numberAt(args, 0);
			if (!(number instanceof Value.Numeric(BigDecimal n))) {
				return number;
			}
			return new Value.Numeric(operator.apply(n).round(context.mathContext()));
		};
	}

	/**
	 * 数値を1つ取り、double で計算する関数を作ります。結果が数値にならなければ #NUM! にします。
	 */
	private static SheetFunction viaDouble(DoubleUnaryOperator operator) {
		return (args, context) -> {
			Value number = numberAt(args, 0);
			if (!(number instanceof Value.Numeric(BigDecimal n))) {
				return number;
			}
			double result = operator.applyAsDouble(n.doubleValue());
			if (Double.isNaN(result) || Double.isInfinite(result)) {
				return Evaluator.INVALID_NUMBER;
			}
			return new Value.Numeric(BigDecimal.valueOf(result).round(context.mathContext()));
		};
	}

	/**
	 * SUM(値, ...)<br>
	 * 直接書いた値は数値に変換して足し(="1" や TRUE も数える)、変換できなければ #VALUE! にします。
	 * 範囲(セルの参照も含む)の中は数値だけを足し、文字列・論理値・空は無視します(DESIGN.md 1.2)。
	 */
	static Value sum(List<Argument> args, FunctionContext context) {
		MathContext mc = context.mathContext();
		BigDecimal total = BigDecimal.ZERO;
		for (Argument arg : args) {
			if (arg instanceof Argument.Single(Value value)) {
				Value number = Evaluator.toNumeric(value);
				if (!(number instanceof Value.Numeric(BigDecimal n))) {
					return number;
				}
				total = total.add(n, mc);
			} else {
				for (Value value : Evaluator.valuesOf(arg)) {
					if (value instanceof Value.Numeric(BigDecimal n)) {
						total = total.add(n, mc);
					}
				}
			}
		}
		return new Value.Numeric(total);
	}

	/**
	 * AVERAGE(値, ...)<br>
	 * 数える値は SUM と同じです。数えた値が1つもなければ #DIV/0! にします。
	 */
	static Value average(List<Argument> args, FunctionContext context) {
		MathContext mc = context.mathContext();
		BigDecimal total = BigDecimal.ZERO;
		long count = 0;
		for (Argument arg : args) {
			if (arg instanceof Argument.Single(Value value)) {
				Value number = Evaluator.toNumeric(value);
				if (!(number instanceof Value.Numeric(BigDecimal n))) {
					return number;
				}
				total = total.add(n, mc);
				count++;
			} else {
				for (Value value : Evaluator.valuesOf(arg)) {
					if (value instanceof Value.Numeric(BigDecimal n)) {
						total = total.add(n, mc);
						count++;
					}
				}
			}
		}
		if (count == 0) {
			return Evaluator.DIVIDE_BY_ZERO;
		}
		return new Value.Numeric(total.divide(BigDecimal.valueOf(count), mc));
	}

	/**
	 * MAX(値, ...) と MIN(値, ...)<br>
	 * 直接書いた値は数値に変換し、変換できなければ #VALUE! にします。範囲の中の文字列・論理値・空は無視します。
	 * 日時だけなら日時を返し、数値と日時が混ざっていれば #VALUE! にします(EXCEL_COMPATIBILITY.md 2.1)。
	 * 比べる値が1つもなければ 0 を返します。
	 *
	 * @param sign MAX なら 1、MIN なら -1
	 */
	private static Value extreme(List<Argument> args, FunctionContext context, int sign) {
		BigDecimal number = null;
		LocalDateTime dateTime = null;
		for (Argument arg : args) {
			boolean direct = arg instanceof Argument.Single;
			for (Value value : Evaluator.valuesOf(arg)) {
				// 直接書いた値が空になるのは IF(TRUE,空のセル) などで、Excel では参照として無視される
				if (direct && !(value instanceof Value.DateTime) && !(value instanceof Value.Empty)) {
					value = Evaluator.toNumeric(value);
				}
				switch (value) {
					case Value.Numeric(BigDecimal n) -> {
						if (number == null || n.compareTo(number) * sign > 0) {
							number = n;
						}
					}
					case Value.DateTime(LocalDateTime d) -> {
						if (dateTime == null || d.compareTo(dateTime) * sign > 0) {
							dateTime = d;
						}
					}
					case Value.Error error -> {
						return error;
					}
					default -> {
						// 範囲の中の文字列・論理値・空は無視する
					}
				}
			}
		}
		if (dateTime != null) {
			return number == null ? new Value.DateTime(dateTime) : MIXED_WITH_DATE_TIME;
		}
		return number == null ? Evaluator.ZERO : new Value.Numeric(number.round(context.mathContext()));
	}

	/**
	 * COUNT(値, ...)<br>
	 * 数値と日時の個数を返します。直接書いた値は、数値に変換できる文字列と論理値も数えます。
	 * エラーは数えずに無視します。
	 */
	static Value count(List<Argument> args, FunctionContext context) {
		long count = 0;
		for (Argument arg : args) {
			boolean direct = arg instanceof Argument.Single;
			for (Value value : Evaluator.valuesOf(arg)) {
				if (value instanceof Value.Numeric || value instanceof Value.DateTime
						|| direct && !(value instanceof Value.Empty) && Evaluator.toNumeric(value) instanceof Value.Numeric) {
					count++;
				}
			}
		}
		return new Value.Numeric(BigDecimal.valueOf(count));
	}

	/**
	 * COUNTA(値, ...)<br>
	 * 空でない値の個数を返します。エラーと、長さ0の文字列も数えます。
	 */
	static Value countA(List<Argument> args, FunctionContext context) {
		long count = 0;
		for (Argument arg : args) {
			for (Value value : Evaluator.valuesOf(arg)) {
				if (!(value instanceof Value.Empty)) {
					count++;
				}
			}
		}
		return new Value.Numeric(BigDecimal.valueOf(count));
	}

	/**
	 * SUMIF(範囲, 条件, [合計する範囲])<br>
	 * 条件に合う位置の数値を足します。合計する範囲を省くと、範囲そのものを足します。
	 * 条件に合わない位置のエラーは無視し、足す値がエラーならそのエラーを返します。
	 * 合計する範囲を書くなら、範囲も並びのあるテーブルの範囲で、大きさが同じでなければ #VALUE! にします。
	 */
	static Value sumIf(List<Argument> args, FunctionContext context) {
		Value criteria = ((Argument.Single) args.get(1)).value();
		if (criteria instanceof Value.Error) {
			return criteria;
		}
		Argument range = args.get(0);
		Argument sumRange = args.size() > 2 ? args.get(2) : range;
		if (args.size() > 2) {
			Argument.Area sumArea = (Argument.Area) sumRange;
			if (!(range instanceof Argument.Area area)) {
				return new Value.Error(Value.ErrorKind.WRONG_VALUE, "A group has no order; SUMIF with a sum range needs a table range");
			}
			if (area.rows() != sumArea.rows() || area.columns() != sumArea.columns()) {
				return new Value.Error(Value.ErrorKind.WRONG_VALUE, "The range and the sum range of SUMIF must have the same size");
			}
		}
		Predicate<Value> condition = Criteria.of(criteria);
		BigDecimal total = BigDecimal.ZERO;
		Iterator<Value> addends = Evaluator.valuesOf(sumRange).iterator();
		for (Value value : Evaluator.valuesOf(range)) {
			Value addend = addends.next();
			if (!condition.test(value)) {
				continue;
			}
			if (addend instanceof Value.Error) {
				return addend;
			}
			if (addend instanceof Value.Numeric(BigDecimal n)) {
				total = total.add(n, context.mathContext());
			}
		}
		return new Value.Numeric(total);
	}

	/**
	 * COUNTIF(範囲, 条件)<br>
	 * 条件に合う値の個数を返します。
	 */
	static Value countIf(List<Argument> args, FunctionContext context) {
		Value criteria = ((Argument.Single) args.get(1)).value();
		if (criteria instanceof Value.Error) {
			return criteria;
		}
		Predicate<Value> condition = Criteria.of(criteria);
		long count = 0;
		for (Value value : Evaluator.valuesOf(args.get(0))) {
			if (condition.test(value)) {
				count++;
			}
		}
		return new Value.Numeric(BigDecimal.valueOf(count));
	}

	/**
	 * DATE(年, 月, 日)<br>
	 * 小数は小さいほうの整数にします。月と日は、範囲を外れたら前後の年や月に繰り越します。
	 * 年が 0 から 1899 なら 1900 を足します。
	 */
	static Value date(List<Argument> args, FunctionContext context) {
		long[] parts = new long[3];
		for (int i = 0; i < parts.length; i++) {
			Value number = numberAt(args, i);
			if (!(number instanceof Value.Numeric(BigDecimal n))) {
				return number;
			}
			if (n.abs().compareTo(MAX_DATE_AMOUNT) > 0) {
				return Evaluator.INVALID_NUMBER;
			}
			// 小さいほうの整数にする(longValue は0に近いほうへ切り捨てる)
			parts[i] = n.longValue();
			if (n.compareTo(BigDecimal.valueOf(parts[i])) < 0) {
				parts[i]--;
			}
		}
		long year = parts[0];
		if (year < 0 || 9999 < year) {
			return Evaluator.INVALID_NUMBER;
		}
		if (year < 1900) {
			year += 1900;
		}
		return dateTimeOf(LocalDate.of((int) year, 1, 1).plusMonths(parts[1] - 1).plusDays(parts[2] - 1));
	}

	/**
	 * YEAR・MONTH・DAY を作ります。日時でなければ #VALUE! にします。空のセルも、入れ忘れに気づけるようにエラーにします。
	 */
	private static SheetFunction datePart(ToIntFunction<LocalDateTime> part) {
		return (args, context) -> ((Argument.Single) args.get(0)).value() instanceof Value.DateTime(LocalDateTime d)
				? new Value.Numeric(BigDecimal.valueOf(part.applyAsInt(d)))
				: DATE_TIME_NEEDED;
	}

	/**
	 * EDATE(日時, 月数) と EOMONTH(日時, 月数)<br>
	 * 月数の小数部分は切り捨てます。結果はいつも0時です。EDATE は、同じ日がなければ月末にします。
	 */
	private static Value addMonths(List<Argument> args, boolean endOfMonth) {
		if (!(((Argument.Single) args.get(0)).value() instanceof Value.DateTime(LocalDateTime d))) {
			return DATE_TIME_NEEDED;
		}
		if (((Argument.Single) args.get(1)).value() instanceof Value.Bool) {
			// ほかの関数と違い、論理値は受け付けない(Excel と同じ)
			return Evaluator.WRONG_VALUE;
		}
		Value months = numberAt(args, 1);
		if (!(months instanceof Value.Numeric(BigDecimal n))) {
			return months;
		}
		if (n.abs().compareTo(MAX_DATE_AMOUNT) > 0) {
			return Evaluator.INVALID_NUMBER;
		}
		LocalDate result = d.toLocalDate().plusMonths(n.longValue());
		return dateTimeOf(endOfMonth ? result.withDayOfMonth(result.lengthOfMonth()) : result);
	}

	private static Value dateTimeOf(LocalDate date) {
		LocalDateTime dateTime = date.atStartOfDay();
		return DateTimes.isInRange(dateTime) ? new Value.DateTime(dateTime) : Evaluator.INVALID_NUMBER;
	}

	/**
	 * 値1つを調べて論理値を返す関数を作ります。エラーを受け取る関数として登録してください。
	 */
	private static SheetFunction test(Predicate<Value> condition) {
		return (args, context) -> new Value.Bool(condition.test(((Argument.Single) args.get(0)).value()));
	}

	/**
	 * ROUND(数値, 桁数)・ROUNDUP(数値, 桁数)・ROUNDDOWN(数値, 桁数) を作ります。<br>
	 * 桁数は小数点以下の桁数で、負なら整数の部分を丸めます。桁数の小数部分は切り捨てます。
	 * シートの丸め方の設定は使いません。
	 */
	private static SheetFunction rounding(RoundingMode mode) {
		return (args, context) -> {
			Value number = numberAt(args, 0);
			if (!(number instanceof Value.Numeric(BigDecimal n))) {
				return number;
			}
			Value digits = numberAt(args, 1);
			if (!(digits instanceof Value.Numeric(BigDecimal d))) {
				return digits;
			}
			return roundTo(n, d, mode, context.mathContext());
		};
	}

	/**
	 * 桁数が極端に大きくても小さくても、巨大な数を作らずに丸めます。
	 */
	private static Value roundTo(BigDecimal n, BigDecimal digits, RoundingMode mode, MathContext mc) {
		// 丸める桁がない
		if (n.signum() == 0 || digits.compareTo(BigDecimal.valueOf(n.scale())) >= 0) {
			return new Value.Numeric(n.round(mc));
		}
		// n の絶対値は 10 の integerDigits 乗より小さい。丸める位がそれより2桁以上大きければ、四捨五入しても0になる
		long integerDigits = (long) n.precision() - n.scale();
		BigDecimal result;
		if (digits.negate().compareTo(BigDecimal.valueOf(integerDigits + 1)) > 0) {
			if (mode != RoundingMode.UP) {
				return Evaluator.ZERO;
			}
			if (digits.compareTo(BigDecimal.valueOf(-MAX_EXPONENT - 1L)) <= 0) {
				return Evaluator.INVALID_NUMBER;
			}
			result = BigDecimal.valueOf(n.signum(), digits.intValue());
		} else {
			result = n.setScale(digits.intValue(), mode);
		}
		// 1.2E+3 ではなく 1200 の形にする
		if (result.scale() < 0 && result.scale() >= -MAX_EXPONENT) {
			result = result.setScale(0);
		}
		return new Value.Numeric(result.round(mc));
	}

	/**
	 * MOD(数値, 除数)<br>
	 * 結果の符号は除数と同じにします(Excel と同じく MOD(-3,2) は 1)。除数が0なら #DIV/0! にします。
	 */
	static Value mod(List<Argument> args, FunctionContext context) {
		Value number = numberAt(args, 0);
		if (!(number instanceof Value.Numeric(BigDecimal n))) {
			return number;
		}
		Value divisor = numberAt(args, 1);
		if (!(divisor instanceof Value.Numeric(BigDecimal d))) {
			return divisor;
		}
		if (d.signum() == 0) {
			return Evaluator.DIVIDE_BY_ZERO;
		}
		BigDecimal quotient = n.divide(d, 0, RoundingMode.FLOOR);
		return new Value.Numeric(n.subtract(d.multiply(quotient)).round(context.mathContext()));
	}

	/**
	 * SQRT(数値)<br>
	 * 負の数なら #NUM! にします。
	 */
	static Value sqrt(List<Argument> args, FunctionContext context) {
		Value number = numberAt(args, 0);
		if (!(number instanceof Value.Numeric(BigDecimal n))) {
			return number;
		}
		if (n.signum() < 0) {
			return Evaluator.INVALID_NUMBER;
		}
		return new Value.Numeric(n.sqrt(context.mathContext()));
	}

	/**
	 * RADIANS(角度)<br>
	 * 度をラジアンに変換します。
	 */
	static Value radians(List<Argument> args, FunctionContext context) {
		Value number = numberAt(args, 0);
		if (!(number instanceof Value.Numeric(BigDecimal n))) {
			return number;
		}
		return new Value.Numeric(n.multiply(PI_VALUE).divide(HALF_TURN_DEGREES, context.mathContext()));
	}

	/**
	 * DEGREES(角度)<br>
	 * ラジアンを度に変換します。
	 */
	static Value degrees(List<Argument> args, FunctionContext context) {
		Value number = numberAt(args, 0);
		if (!(number instanceof Value.Numeric(BigDecimal n))) {
			return number;
		}
		return new Value.Numeric(n.multiply(HALF_TURN_DEGREES).divide(PI_VALUE, context.mathContext()));
	}

	/**
	 * AND(論理値, ...) と OR(論理値, ...)<br>
	 * 直接書いた値は論理値に変換し、変換できなければ #VALUE! にします。
	 * 範囲(セルの参照も含む)の中は論理値と数値だけを見て、文字列と空は無視します。
	 * 見る値が1つもなければ #VALUE! にします。
	 */
	static Value logical(List<Argument> args, boolean isAnd) {
		boolean result = isAnd;
		boolean found = false;
		for (Argument arg : args) {
			if (arg instanceof Argument.Single(Value value)) {
				Value bool = Evaluator.toBool(value);
				if (!(bool instanceof Value.Bool(Boolean b))) {
					return bool;
				}
				result = isAnd ? result && b : result || b;
				found = true;
			} else {
				for (Value value : Evaluator.valuesOf(arg)) {
					if ((value instanceof Value.Bool || value instanceof Value.Numeric)
							&& Evaluator.toBool(value) instanceof Value.Bool(Boolean b)) {
						result = isAnd ? result && b : result || b;
						found = true;
					}
				}
			}
		}
		return found ? new Value.Bool(result) : Evaluator.WRONG_VALUE;
	}

	/**
	 * NOT(論理値)
	 */
	static Value not(List<Argument> args, FunctionContext context) {
		Value bool = Evaluator.toBool(((Argument.Single) args.get(0)).value());
		if (!(bool instanceof Value.Bool(Boolean b))) {
			return bool;
		}
		return new Value.Bool(!b);
	}

	/**
	 * IF(条件, 真の場合, [偽の場合])<br>
	 * 使う側の引数だけを計算します。偽の場合を省略して条件が偽なら FALSE を返します。
	 */
	static Value ifFunction(LazyFunction.Arguments args) {
		if (args.size() < 2 || 3 < args.size()) {
			return Evaluator.WRONG_VALUE;
		}
		Value condition = Evaluator.toBool(args.evaluate(0));
		if (!(condition instanceof Value.Bool(Boolean b))) {
			return condition;
		}
		if (b) {
			return args.evaluate(1);
		}
		return args.size() == 3 ? args.evaluate(2) : new Value.Bool(false);
	}

	/**
	 * IFERROR(値, エラーの場合) と IFNA(値, #N/A の場合)<br>
	 * 値がエラー(IFNA なら #N/A)のときだけ、2つめの引数を計算します。
	 */
	static Value ifErrorFunction(LazyFunction.Arguments args, boolean onlyNotAvailable) {
		if (args.size() != 2) {
			return Evaluator.WRONG_VALUE;
		}
		Value value = args.evaluate(0);
		if (value instanceof Value.Error error
				&& (!onlyNotAvailable || error.kind() == Value.ErrorKind.NOT_AVAILABLE)) {
			return args.evaluate(1);
		}
		return value;
	}

	/**
	 * CHOOSE(番号, 値1, [値2], ...)<br>
	 * 番号の小数部分は切り捨てます。番号が1から値の個数までになければ #VALUE! にします。選んだ値だけを計算します。
	 */
	static Value choose(LazyFunction.Arguments args) {
		if (args.size() < 2) {
			return Evaluator.WRONG_VALUE;
		}
		Value index = Evaluator.toNumeric(args.evaluate(0));
		if (!(index instanceof Value.Numeric(BigDecimal n))) {
			return index;
		}
		BigDecimal position = n.setScale(0, RoundingMode.DOWN);
		if (position.signum() <= 0 || position.compareTo(BigDecimal.valueOf(args.size() - 1)) > 0) {
			return Evaluator.WRONG_VALUE;
		}
		return args.evaluate(position.intValueExact());
	}

}
