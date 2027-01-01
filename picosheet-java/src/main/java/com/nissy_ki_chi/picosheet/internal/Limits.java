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

import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

/**
 * 値の大きさの上限です(DESIGN.md 3.24)。<br>
 * 1つの式で時間やメモリを使い切らないように、数値・文字列・有効桁数の大きさを制限します。
 */
public final class Limits {

	/**
	 * 数値の整数の部分と、小数点以下の桁数の上限です。
	 */
	public static final int MAX_DIGITS = 10_000;

	/**
	 * シートの有効桁数の上限です。
	 */
	public static final int MAX_PRECISION = 1000;

	/**
	 * 計算で作る文字列の長さの上限です(Excel のセルと同じ)。
	 */
	public static final int MAX_TEXT_LENGTH = 32_767;

	/**
	 * 式の長さの上限です(Excel と同じ)。1つの値だけの文字列には当てはめません(DESIGN.md 3.28)。
	 */
	public static final int MAX_FORMULA_LENGTH = 8192;

	/**
	 * 括弧・関数・前置の符号の、入れ子の深さの上限です。
	 */
	public static final int MAX_NESTING = 100;

	/**
	 * 式の木の深さの上限です。1+1+1 のように演算子をつなぐと、1つごとに深くなります。<br>
	 * 木をたどる処理は再帰なので、スレッドのスタックが512KBでも足りる深さにする。
	 */
	public static final int MAX_TREE_DEPTH = 500;

	static final Value.Error NUMBER_TOO_LARGE = new Value.Error(ErrorKind.INVALID_NUMBER,
			"The number has more than " + MAX_DIGITS + " digits");

	static final Value.Error TEXT_TOO_LONG = new Value.Error(ErrorKind.WRONG_VALUE,
			"The text is longer than " + MAX_TEXT_LENGTH + " characters");

	private Limits() {
	}

	/**
	 * シートに設定する MathContext を確かめます。
	 * @return 渡されたもの
	 * @throws IllegalArgumentException 有効桁数が上限を超える場合
	 */
	public static MathContext checkPrecision(MathContext mc) {
		if (mc != null && mc.getPrecision() > MAX_PRECISION) {
			throw new IllegalArgumentException("有効桁数は" + MAX_PRECISION + "以下にしてください: " + mc.getPrecision());
		}
		return mc;
	}

	/**
	 * セルに入れられる大きさの数値かどうかを返します。
	 */
	public static boolean isAllowed(BigDecimal number) {
		if (number.signum() == 0) {
			return true;
		}
		// 上限の桁まで小さい数でも、有効桁数の分は持てるようにする
		return !isTooLarge(number) && !isTooSmall(number)
				&& (number.scale() <= MAX_DIGITS + MAX_PRECISION
						|| number.stripTrailingZeros().scale() <= MAX_DIGITS + MAX_PRECISION);
	}

	/**
	 * セルに入れる数値を確かめます。
	 * @return 渡された数値。0E-999999 のような0は、ふつうの0にする
	 * @throws IllegalArgumentException 桁数が上限を超える場合
	 */
	public static BigDecimal checkNumber(BigDecimal number) {
		if (!isAllowed(number)) {
			// 数値そのものは、書くと巨大な文字列になることがあるので書かない
			throw new IllegalArgumentException("数値の桁数が多すぎます(整数の部分も小数点以下も" + MAX_DIGITS + "桁まで)");
		}
		return number.signum() == 0 && Math.abs((long) number.scale()) > MAX_DIGITS ? BigDecimal.ZERO : number;
	}

	/**
	 * 計算した数値を上限に収めます。<br>
	 * 大きすぎれば #NUM! に、小さすぎれば0にします。有効桁数が0(無制限)のときは、丸めずに持てない数値を #NUM! にします。
	 */
	static Value limit(Value.Numeric numeric, MathContext mc) {
		BigDecimal number = numeric.value();
		if (Math.abs((long) number.scale()) <= MAX_DIGITS && !isTooLarge(number)) {
			// ほとんどの数値はここで終わる
			return numeric;
		}
		if (number.signum() == 0) {
			return Evaluator.ZERO;
		}
		if (isTooLarge(number)) {
			return NUMBER_TOO_LARGE;
		}
		boolean exact = mc.getPrecision() == 0;
		if (!exact && isTooSmall(number)) {
			return Evaluator.ZERO;
		}
		int maxScale = exact ? MAX_DIGITS : 2 * MAX_DIGITS;
		if (number.scale() <= maxScale) {
			return numeric;
		}
		// 末尾の0を除けば収まることがある(1.0^20000 など)
		BigDecimal stripped = number.stripTrailingZeros();
		if (stripped.scale() > maxScale) {
			return NUMBER_TOO_LARGE;
		}
		return new Value.Numeric(stripped.scale() < 0 ? stripped.setScale(0) : stripped);
	}

	/**
	 * 絶対値が 10 の MAX_DIGITS 乗以上かどうかを返します。
	 */
	private static boolean isTooLarge(BigDecimal number) {
		return number.signum() != 0 && (long) number.precision() - number.scale() > MAX_DIGITS;
	}

	/**
	 * 絶対値が 10 の -MAX_DIGITS 乗より小さいかどうかを返します。
	 */
	private static boolean isTooSmall(BigDecimal number) {
		return (long) number.precision() - number.scale() <= -MAX_DIGITS;
	}
}
