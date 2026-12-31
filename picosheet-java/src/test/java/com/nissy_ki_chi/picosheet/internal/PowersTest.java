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

import junit.framework.TestCase;

/**
 * Powers(べき乗の計算)のテスト。期待値は Python の decimal で求めた。
 */
public class PowersTest extends TestCase {

	private static final MathContext MC16 = MathContext.DECIMAL64;
	private static final MathContext MC34 = MathContext.DECIMAL128;

	private static BigDecimal power(String base, String exponent, MathContext mc) {
		return Powers.power(new BigDecimal(base), new BigDecimal(exponent), mc);
	}

	private static void assertPower(String expected, String base, String exponent, MathContext mc) {
		BigDecimal actual = power(base, exponent, mc);
		assertTrue(base + "^" + exponent + " : expected " + expected + " but " + actual,
				new BigDecimal(expected).compareTo(actual) == 0);
	}

	private static void assertFails(String base, String exponent, MathContext mc) {
		BigDecimal actual;
		try {
			actual = power(base, exponent, mc);
		} catch (ArithmeticException e) {
			return;
		}
		fail(base + "^" + exponent + " : " + actual);
	}

	/**
	 * 有効桁数どおりの値になること
	 */
	public void testPrecision() {
		assertPower("2.353107123980212909110057368314297", "2", "1.234567", MC34);
		assertPower("3.147521672492617440467513336202788E-17", "123.456", "-7.89", MC34);
		assertPower("1.4142135623730950488016887242096980785696718753769480731766797379907324784621070388503875343276415727350138462309122970249248360558507372126441214970999358314132226659275055927557999505011527820605715", "2", "0.5", new MathContext(200));
	}

	/**
	 * double の範囲を超える値と、1に近い底を扱えること
	 */
	public void testBeyondDouble() {
		assertPower("1E+200", "1E+400", "0.5", MC16);
		assertPower("1E-200", "1E-400", "0.5", MC16);
		assertPower("3.162277660168379E-401", "10", "-400.5", MC16);
		assertPower("2.718281828459045235360287471352662", "1.00000000000000000001", "100000000000000000000.5", MC34);
		// int に収まらない整数の指数
		assertPower("2.718281828323131", "1.0000000001", "10000000000", MC16);
		assertPower("-1", "-1", "10000000001", MC16);
	}

	/**
	 * 大きすぎる結果は例外、小さすぎる結果は0になり、計算が終わらなくならないこと
	 */
	public void testOutOfRange() {
		assertFails("10", "1000000000.5", MC16);
		assertFails("2", "1E+1000000000", MC16);
		assertPower("0", "10", "-1000000000.5", MC16);
		assertPower("0", "0.5", "1E+1000000000", MC16);
		assertPower("1", "2", "1E-1000000000", MC16);
	}

	/**
	 * 0.5 乗が、どの丸め方でも BigDecimal.sqrt と同じになること
	 */
	public void testSameAsSqrt() {
		for (RoundingMode mode : RoundingMode.values()) {
			if (mode == RoundingMode.UNNECESSARY) {
				continue;
			}
			for (int precision : new int[] {1, 7, 16, 34}) {
				MathContext mc = new MathContext(precision, mode);
				for (int i = 1; i <= 50; i++) {
					BigDecimal x = BigDecimal.valueOf(i * 25L, i % 5);
					assertPower(x.sqrt(mc).toString(), x.toString(), "0.5", mc);
				}
			}
		}
	}

	/**
	 * 1/q を丸めた指数で、q 乗した数が元に戻ること
	 */
	public void testRoundedFraction() {
		for (RoundingMode mode : new RoundingMode[] {RoundingMode.HALF_EVEN, RoundingMode.FLOOR, RoundingMode.UP}) {
			for (int precision : new int[] {9, 16, 34}) {
				MathContext mc = new MathContext(precision, mode);
				for (int q = 2; q <= 12; q++) {
					String exponent = BigDecimal.ONE.divide(BigDecimal.valueOf(q), mc).toString();
					for (int b = 2; b <= 12; b++) {
						assertPower(String.valueOf(b), BigDecimal.valueOf(b).pow(q).toString(), exponent, mc);
					}
				}
			}
		}
		// 桁の少ない小数は、近い分数とみなさない(0.333 は 1/3 ではない)
		assertPower("9.977000638225533", "1000", "0.333", MC16);
		assertFails("-8", "0.333", MC16);
	}

	/**
	 * 結果がほとんど1でも、切り上げと切り捨てが正しいこと
	 */
	public void testNearOne() {
		assertPower("1.01", "1.00000000000000000001", "0.5", new MathContext(3, RoundingMode.UP));
		assertPower("0.999", "0.99999999999999999999", "0.5", new MathContext(3, RoundingMode.DOWN));
		assertPower("1", "1.00000000000000000001", "0.5", MC16);
	}

	/**
	 * 有効桁数が0のときと UNNECESSARY のときは、割り切れる値だけを返すこと
	 */
	public void testExact() {
		MathContext unnecessary = new MathContext(16, RoundingMode.UNNECESSARY);
		for (MathContext mc : new MathContext[] {MathContext.UNLIMITED, unnecessary}) {
			assertPower("1.5", "2.25", "0.5", mc);
			assertPower("8", "4", "1.5", mc);
			assertPower("0.125", "4", "-1.5", mc);
			assertFails("2", "0.5", mc);
			assertFails("9", "-0.5", mc);
			assertFails("3", "-1", mc);
			assertFails("2", "0.0001", mc);
		}
		assertPower("7.888609052210118054117285652827862296732064351090230047702789306640625E-31", "2", "-100",
				MathContext.UNLIMITED);
		// 桁が多すぎるものは計算しない
		assertFails("2", "-999999999", MathContext.UNLIMITED);
	}
}
