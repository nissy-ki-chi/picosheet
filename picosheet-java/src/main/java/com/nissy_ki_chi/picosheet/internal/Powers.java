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
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * べき乗を BigDecimal で計算します(DESIGN.md 3.23)。<br>
 * 指数が整数なら BigDecimal.pow を使い、そうでなければ exp(指数 × ln(底)) を、有効桁数より多い桁で計算して丸めます。
 */
final class Powers {

	/**
	 * 整数の指数の上限です。BigDecimal.pow(int, MathContext) の上限に合わせます。
	 */
	private static final int MAX_EXPONENT = 999_999_999;

	/**
	 * 分数とみなす指数の分母の上限です。
	 */
	private static final int MAX_DENOMINATOR = 1000;

	/**
	 * 丸めずに計算するときの、結果のすべての桁数(整数の部分と小数点以下)の上限です。
	 */
	private static final int MAX_EXACT_DIGITS = 2 * Limits.MAX_DIGITS;

	/**
	 * 途中の計算で、有効桁数より多く持つ桁数です。
	 */
	private static final int GUARD_DIGITS = 12;

	/**
	 * 10 の自然対数です(150桁)。これより多い桁が要るときは計算します。
	 */
	private static final BigDecimal LN_10 = new BigDecimal(
			"2.30258509299404568401799145468436420760110148862877297603332790096757260967735248023599720508959829834196778404228624863340952546508280675666628736909878");

	/**
	 * 分数です。分母は正の数です。
	 */
	private record Fraction(BigInteger numerator, int denominator) {
	}

	private Powers() {
	}

	/**
	 * べき乗を計算します。底が0のときは、呼び出し側で扱います。
	 *
	 * @param base 底(0以外)
	 * @param exponent 指数
	 * @param mc 有効桁数と丸め方。有効桁数が0(無制限)なら、割り切れる値だけを返す
	 * @return 計算結果
	 * @throws ArithmeticException 結果が実数にならない、大きすぎる、または割り切れずに丸められない場合
	 */
	static BigDecimal power(BigDecimal base, BigDecimal exponent, MathContext mc) {
		BigDecimal y = exponent.stripTrailingZeros();
		boolean integer = y.scale() <= 0;
		if (integer && magnitude(y) <= 9) {
			int n = y.intValueExact();
			if (mc.getPrecision() == 0) {
				return exactPower(base, BigInteger.valueOf(n));
			}
			try {
				return base.pow(n, mc);
			} catch (ArithmeticException e) {
				// 指数の桁数が有効桁数より多い場合など。下の方法で計算する
			}
		}

		// 整数(分母が1)か、小さい分母の分数なら、その分数。どちらでもなければ null
		Fraction fraction = integer ? null : toFraction(y, mc);
		boolean negative = false;
		if (base.signum() < 0) {
			if (integer) {
				negative = y.scale() == 0 && y.unscaledValue().testBit(0);
			} else if (fraction != null && fraction.numerator().abs().equals(BigInteger.ONE)
					&& fraction.denominator() % 2 != 0) {
				// Excel は、指数が 1/奇数 のときだけ負の数の根を求める((-8)^(1/3) は -2、(-8)^(2/3) は #NUM!)
				negative = true;
			} else {
				throw new ArithmeticException("Fractional power of a negative number");
			}
		}
		BigDecimal x = base.abs();
		// 丸め方は符号で変わる(FLOOR など)ので、丸める前に符号を付ける
		BigDecimal sign = negative ? BigDecimal.ONE.negate() : BigDecimal.ONE;
		if (x.compareTo(BigDecimal.ONE) == 0) {
			return sign;
		}
		if (mc.getPrecision() == 0 || mc.getRoundingMode() == RoundingMode.UNNECESSARY) {
			BigDecimal exact;
			if (integer) {
				if (magnitude(y) > 10) {
					throw new ArithmeticException("Exponent too large");
				}
				exact = exactPower(x, y.toBigIntegerExact());
			} else if (fraction != null) {
				exact = exactPower(exactRoot(x, fraction.denominator()), fraction.numerator());
			} else {
				throw new ArithmeticException("Result is not a terminating decimal");
			}
			return tidy(exact.multiply(sign).round(mc), mc);
		}
		return approximatePower(x, y, integer, fraction, sign, mc);
	}

	/**
	 * exp(y × ln(x)) を計算して丸めます。x は1以外の正の数です。
	 */
	private static BigDecimal approximatePower(BigDecimal x, BigDecimal y, boolean integer, Fraction fraction,
			BigDecimal sign, MathContext mc) {
		// x = m × 10^k(m は約0.32から3.2)
		long k = magnitude(x) - 1;
		BigDecimal m = new BigDecimal(x.unscaledValue(), x.precision() - 1);
		if (m.doubleValue() > 3.2) {
			m = m.movePointLeft(1);
			k++;
		}

		// 先に結果の大きさを見積もる。大きすぎれば計算せず、そうでなければ必要な桁数を決める
		MathContext rough = MathContext.DECIMAL64;
		BigDecimal roughLog = k == 0 && isNearOne(m)
				? m.subtract(BigDecimal.ONE).round(rough)
				: BigDecimal.valueOf(Math.log(m.doubleValue()) + k * Math.log(10));
		long logMagnitude = magnitude(y) + magnitude(roughLog);
		BigDecimal roughResult = logMagnitude > 12 ? null : y.multiply(roughLog, rough);
		// 見積もりの誤差があるので、ln(10^MAX_DIGITS) より少し大きい値と比べ、最後にもう一度確かめる
		if (roughResult == null || roughResult.abs().compareTo(BigDecimal.valueOf(2.6 * Limits.MAX_DIGITS)) > 0) {
			return outOfRange(y.signum() * roughLog.signum() > 0);
		}
		int precision = mc.getPrecision();
		int digits = Math.addExact(precision, GUARD_DIGITS + (int) Math.max(0, logMagnitude));
		int logDigits = Math.addExact(digits, 14);

		MathContext work = new MathContext(digits + 4);
		BigDecimal ln10 = ln10(logDigits);
		BigDecimal log = ln(m, digits + 4);
		if (k != 0) {
			log = log.add(ln10.multiply(BigDecimal.valueOf(k)), work);
		}
		BigDecimal product = fraction == null
				? y.multiply(log, work)
				: new BigDecimal(fraction.numerator()).multiply(log)
						.divide(BigDecimal.valueOf(fraction.denominator()), work);

		if (magnitude(product) < -precision - 2L) {
			// 結果はほとんど1だが、ちょうど1にはならない。切り上げや切り捨てが正しく働くように、ずれの向きだけを残す
			BigDecimal shift = BigDecimal.valueOf(product.signum()).scaleByPowerOfTen(-precision - 3);
			return tidy(BigDecimal.ONE.add(shift).multiply(sign).round(mc), mc);
		}

		// exp(product) = 10^n × exp(remainder)
		BigDecimal n = product.divide(ln10, 0, RoundingMode.HALF_EVEN);
		BigDecimal remainder = product.subtract(n.multiply(ln10));
		BigDecimal result = exp(remainder, precision + GUARD_DIGITS);
		long resultExponent = n.longValueExact() + magnitude(result) - 1;
		if (resultExponent >= Limits.MAX_DIGITS || resultExponent < -Limits.MAX_DIGITS) {
			return outOfRange(resultExponent > 0);
		}
		result = result.scaleByPowerOfTen(n.intValueExact());

		// 1000^(1/3) のように割り切れる値は、計算の誤差で 9.99...98 になる。
		// 切り捨てなどの丸め方でも 10 になるように、誤差より上の桁で先に丸める
		if (integer || fraction != null) {
			BigDecimal snapped = result.round(new MathContext(precision + GUARD_DIGITS - 4)).stripTrailingZeros();
			if (snapped.precision() <= precision + 1) {
				result = snapped;
			}
		}
		return tidy(result.multiply(sign).round(mc), mc);
	}

	/**
	 * 結果が大きすぎるときは例外にし、小さすぎるときは0にします。
	 */
	private static BigDecimal outOfRange(boolean tooLarge) {
		if (tooLarge) {
			throw new ArithmeticException("Overflow");
		}
		return BigDecimal.ZERO;
	}

	/**
	 * 末尾の0を取ります(4^0.5 が 2.000000000000000 にならないように)。
	 * 有効桁数に収まる整数は、指数表記にならないよう scale を0にします。
	 */
	private static BigDecimal tidy(BigDecimal value, MathContext mc) {
		BigDecimal number = value.stripTrailingZeros();
		if (number.scale() >= 0) {
			return number;
		}
		int precision = mc.getPrecision() == 0 ? Limits.MAX_DIGITS : mc.getPrecision();
		return number.setScale((int) Math.min(0, precision - magnitude(number)));
	}

	/**
	 * 整数の部分の桁数です(0.05 なら -1)。
	 */
	private static long magnitude(BigDecimal value) {
		return (long) value.precision() - value.scale();
	}

	private static boolean isNearOne(BigDecimal value) {
		return Math.abs(value.doubleValue() - 1) < 0.05;
	}

	/**
	 * 指数を、分母の小さい分数に直します。<br>
	 * ちょうどその分数になるときのほか、割り切れない分数を有効桁数で丸めた値(1/3 を計算した 0.3333333333333333 など)
	 * も、元の分数とみなします。どちらでもなければ null を返します。
	 */
	private static Fraction toFraction(BigDecimal y, MathContext mc) {
		BigDecimal a = y.abs();
		if (magnitude(a) < -3) {
			// 分子が1以上で分母が上限以下の分数より小さい
			return null;
		}
		boolean rounded = mc.getPrecision() > 0 && mc.getRoundingMode() != RoundingMode.UNNECESSARY;
		// 小数点より下にある桁数。少ないときに大きい分母を認めると、別の数を分数と取り違える
		long decimals = mc.getPrecision() - Math.max(magnitude(a), 0);

		// 連分数で近い分数を順に作る
		MathContext work = new MathContext(Math.max(a.precision(), mc.getPrecision()) + 20);
		BigInteger previousNumerator = BigInteger.ONE;
		BigInteger previousDenominator = BigInteger.ZERO;
		BigInteger part = a.toBigInteger();
		BigInteger numerator = part;
		BigInteger denominator = BigInteger.ONE;
		BigDecimal rest = a.subtract(new BigDecimal(part));
		while (denominator.compareTo(BigInteger.valueOf(MAX_DENOMINATOR)) <= 0) {
			int q = denominator.intValueExact();
			BigDecimal p = new BigDecimal(numerator);
			BigDecimal divisor = BigDecimal.valueOf(q);
			boolean found = a.multiply(divisor).compareTo(p) == 0;
			if (!found && rounded && 1000L * q * q < Math.pow(10, decimals)) {
				// 丸め方によっては、-(1/3) と (-1)/3 で値が違う
				found = p.divide(divisor, mc).compareTo(a) == 0
						|| p.negate().divide(divisor, mc).negate().compareTo(a) == 0;
			}
			if (found) {
				return new Fraction(y.signum() < 0 ? numerator.negate() : numerator, q);
			}
			if (rest.signum() == 0 || magnitude(rest) < -3) {
				// 次の分母は上限を超える
				return null;
			}
			BigDecimal inverse = BigDecimal.ONE.divide(rest, work);
			part = inverse.toBigInteger();
			rest = inverse.subtract(new BigDecimal(part));
			BigInteger nextNumerator = part.multiply(numerator).add(previousNumerator);
			BigInteger nextDenominator = part.multiply(denominator).add(previousDenominator);
			previousNumerator = numerator;
			previousDenominator = denominator;
			numerator = nextNumerator;
			denominator = nextDenominator;
		}
		return null;
	}

	/**
	 * 整数乗を丸めずに計算します。割り切れないか、桁数が多すぎれば例外にします。
	 */
	private static BigDecimal exactPower(BigDecimal base, BigInteger exponent) {
		BigDecimal b = base.stripTrailingZeros();
		if (exponent.signum() < 0) {
			// 割り切れなければ ArithmeticException になる
			b = BigDecimal.ONE.divide(b).stripTrailingZeros();
		} else if (!hasTooManyDigits(base, exponent)) {
			// 1.50^2 が 2.2500 になるように、できれば末尾の0を残す
			b = base;
		}
		BigInteger n = exponent.abs();
		if (n.compareTo(BigInteger.valueOf(MAX_EXPONENT)) > 0) {
			throw new ArithmeticException("Exponent too large");
		}
		if (hasTooManyDigits(b, n)) {
			throw new ArithmeticException("Too many digits");
		}
		BigDecimal result = b.pow(n.intValue());
		// 10^20 は 1E+20 ではなく 100000000000000000000 にする
		return result.scale() < 0 && magnitude(result) <= Limits.MAX_DIGITS ? result.setScale(0) : result;
	}

	/**
	 * 整数乗の結果の桁数が、丸めずに計算するときの上限を必ず超えるかを、計算せずに調べます。
	 */
	private static boolean hasTooManyDigits(BigDecimal base, BigInteger exponent) {
		// |u| は 2^(bitLength-1) 以上なので、u^n は少なくとも (bitLength-1) × n × log10(2) 桁になる
		int bits = base.unscaledValue().abs().bitLength() - 1;
		return bits * Math.log10(2) * exponent.doubleValue() > MAX_EXACT_DIGITS;
	}

	/**
	 * 正の数の q 乗根を丸めずに計算します。割り切れなければ例外にします。
	 */
	private static BigDecimal exactRoot(BigDecimal value, int q) {
		BigDecimal x = value.stripTrailingZeros();
		BigInteger u = x.unscaledValue();
		if (x.scale() % q == 0) {
			BigInteger root = floorRoot(u, q);
			if (root.pow(q).equals(u)) {
				return new BigDecimal(root, x.scale() / q);
			}
		}
		throw new ArithmeticException("Root is not a terminating decimal");
	}

	/**
	 * 正の整数の q 乗根を、整数に切り捨てて返します(ニュートン法)。
	 */
	private static BigInteger floorRoot(BigInteger value, int q) {
		if (value.bitLength() <= q) {
			// 2^q より小さい
			return BigInteger.ONE;
		}
		BigInteger divisor = BigInteger.valueOf(q);
		BigInteger multiplier = BigInteger.valueOf(q - 1);
		BigInteger root = BigInteger.ONE.shiftLeft((value.bitLength() + q - 1) / q);
		while (true) {
			BigInteger next = root.multiply(multiplier).add(value.divide(root.pow(q - 1))).divide(divisor);
			if (next.compareTo(root) >= 0) {
				return root;
			}
			root = next;
		}
	}

	private static BigDecimal ln10(int digits) {
		if (digits < LN_10.precision()) {
			return LN_10;
		}
		// 10 = 2.5 × 2^2
		return ln(new BigDecimal("2.5"), digits + 3).add(ln(BigDecimal.TWO, digits + 3).multiply(BigDecimal.TWO));
	}

	/**
	 * 自然対数を計算します。m は約0.32から3.2の数です。
	 */
	private static BigDecimal ln(BigDecimal m, int digits) {
		if (isNearOne(m)) {
			return lnNearOne(m, digits);
		}
		// double の対数を a とすると、ln(m) = a + ln(m / exp(a))。m / exp(a) はほぼ1なので速く求まる
		BigDecimal a = BigDecimal.valueOf(Math.log(m.doubleValue()));
		BigDecimal ratio = m.divide(exp(a, digits + 4), new MathContext(digits + 6));
		return a.add(lnNearOne(ratio, digits), new MathContext(digits + 4));
	}

	/**
	 * 1に近い数の自然対数を計算します。<br>
	 * z = (m-1)/(m+1) とすると、ln(m) = 2(z + z^3/3 + z^5/5 + ...)
	 */
	private static BigDecimal lnNearOne(BigDecimal m, int digits) {
		MathContext work = new MathContext(digits + 6);
		BigDecimal z = m.subtract(BigDecimal.ONE).divide(m.add(BigDecimal.ONE), work);
		if (z.signum() == 0) {
			return BigDecimal.ZERO;
		}
		BigDecimal square = z.multiply(z, work);
		BigDecimal power = z;
		BigDecimal sum = z;
		for (int i = 3;; i += 2) {
			power = power.multiply(square, work);
			BigDecimal term = power.divide(BigDecimal.valueOf(i), work);
			if (magnitude(term) < magnitude(sum) - work.getPrecision()) {
				return sum.multiply(BigDecimal.TWO, work);
			}
			sum = sum.add(term, work);
		}
	}

	/**
	 * 指数関数を計算します。r は絶対値が2より小さい数です。<br>
	 * r を 2^halvings で割ってテイラー展開で求め、halvings 回2乗します。
	 */
	private static BigDecimal exp(BigDecimal r, int digits) {
		int halvings = (int) Math.sqrt(digits) / 2 + 4;
		MathContext work = new MathContext(digits + halvings / 3 + 6);
		BigDecimal h = r.divide(new BigDecimal(BigInteger.ONE.shiftLeft(halvings)), work);
		BigDecimal term = BigDecimal.ONE;
		BigDecimal sum = BigDecimal.ONE;
		for (int i = 1;; i++) {
			term = term.multiply(h, work).divide(BigDecimal.valueOf(i), work);
			if (term.signum() == 0 || magnitude(term) < -work.getPrecision()) {
				break;
			}
			sum = sum.add(term, work);
		}
		for (int i = 0; i < halvings; i++) {
			sum = sum.multiply(sum, work);
		}
		return sum;
	}
}
