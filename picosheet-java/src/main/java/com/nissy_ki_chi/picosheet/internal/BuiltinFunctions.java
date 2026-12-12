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
import java.util.List;
import java.util.function.DoubleUnaryOperator;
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

	private BuiltinFunctions() {
	}

	static void registerTo(FunctionTable registry) {
		FunctionSpec values = FunctionSpec.of(ParameterKind.ANY).withRepeated(ParameterKind.ANY);
		FunctionSpec oneValue = FunctionSpec.of(ParameterKind.VALUE);
		FunctionSpec twoValues = FunctionSpec.of(ParameterKind.VALUE, ParameterKind.VALUE);

		// 集計
		register(registry, "SUM", values, BuiltinFunctions::sum);
		register(registry, "AVERAGE", values, BuiltinFunctions::average);

		// 数値
		register(registry, "ABS", oneValue, unary(BigDecimal::abs));
		register(registry, "INT", oneValue, unary(n -> n.setScale(0, RoundingMode.FLOOR)));
		register(registry, "MOD", twoValues, BuiltinFunctions::mod);
		register(registry, "SQRT", oneValue, BuiltinFunctions::sqrt);
		register(registry, "PI", FunctionSpec.of(), (args, context) -> new Value.Numeric(PI_VALUE.round(context.mathContext())));
		register(registry, "RADIANS", oneValue, BuiltinFunctions::radians);
		register(registry, "DEGREES", oneValue, BuiltinFunctions::degrees);
		register(registry, "SIN", oneValue, viaDouble(Math::sin));
		register(registry, "COS", oneValue, viaDouble(Math::cos));
		register(registry, "TAN", oneValue, viaDouble(Math::tan));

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
