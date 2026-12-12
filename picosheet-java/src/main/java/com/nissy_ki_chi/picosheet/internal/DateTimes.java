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
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.Value;

/**
 * 日時の文字列の読み書きと、日時の計算をまとめたクラスです(DESIGN.md 3.12)。<br>
 * 日時は 0000-01-01T00:00:00.000 から 9999-12-31T23:59:59.999 まで、ミリ秒の精度で扱います。
 * タイムゾーンは持ちません。
 */
public final class DateTimes {

	/**
	 * 扱える一番前の日時
	 */
	static final LocalDateTime MIN = LocalDateTime.of(0, 1, 1, 0, 0);

	/**
	 * 扱える一番後の日時
	 */
	static final LocalDateTime MAX = LocalDateTime.of(9999, 12, 31, 23, 59, 59, 999_000_000);

	/**
	 * 1日のミリ秒
	 */
	private static final BigDecimal MILLIS_PER_DAY = BigDecimal.valueOf(86_400_000L);

	/**
	 * 文字列にするときの形。日付だけの値も0時ちょうどの値も、時刻を省略しない
	 */
	private static final DateTimeFormatter FORMAT =
			DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS").withResolverStyle(ResolverStyle.STRICT);

	/**
	 * 読む形。ISO 8601 の拡張形式のうち、年月から始めて右側だけを省略した形。
	 * 日付と時刻の区切りは T か半角の空白1個。秒の小数は1～3桁
	 */
	private static final Pattern READABLE = Pattern.compile(
			"(\\d{4})-(\\d{2})(?:-(\\d{2})(?:[T ](\\d{2})(?::(\\d{2})(?::(\\d{2})(?:\\.(\\d{1,3}))?)?)?)?)?");

	private DateTimes() {
	}

	/**
	 * 日時を文字列にします(2026-05-10T00:00:00.000 の形)。
	 */
	public static String format(LocalDateTime dateTime) {
		return FORMAT.format(dateTime);
	}

	/**
	 * 文字列を日時として読みます。省略した部分は、月初・0時・0分・0秒・.000 で補います。
	 * @return 読めない形や、存在しない日時(2026-02-30 など)なら空
	 */
	public static Optional<LocalDateTime> parse(String text) {
		Matcher m = READABLE.matcher(text);
		if (!m.matches()) {
			return Optional.empty();
		}
		try {
			int year = Integer.parseInt(m.group(1));
			int month = Integer.parseInt(m.group(2));
			int day = intOr(m.group(3), 1);
			int hour = intOr(m.group(4), 0);
			int minute = intOr(m.group(5), 0);
			int second = intOr(m.group(6), 0);
			String fraction = m.group(7);
			// 小数の桁を3桁にそろえる(.5 は 500 ミリ秒)
			int millis = fraction == null ? 0 : Integer.parseInt((fraction + "00").substring(0, 3));
			return Optional.of(LocalDateTime.of(year, month, day, hour, minute, second, millis * 1_000_000));
		} catch (DateTimeException e) {
			return Optional.empty();
		}
	}

	private static int intOr(String digits, int defaultValue) {
		return digits == null ? defaultValue : Integer.parseInt(digits);
	}

	/**
	 * 扱える範囲の日時かどうかを返します。
	 */
	public static boolean isInRange(LocalDateTime dateTime) {
		return !dateTime.isBefore(MIN) && !dateTime.isAfter(MAX);
	}

	/**
	 * 日時に日数を足します。日数の小数の部分は時刻として足し、最も近いミリ秒に丸めます。
	 * @return 結果の日時。扱える範囲を外れたら #NUM!
	 */
	static Value plusDays(LocalDateTime dateTime, BigDecimal days) {
		BigDecimal millis = days.multiply(MILLIS_PER_DAY).setScale(0, RoundingMode.HALF_UP);
		// 範囲の端から端までより長い日数は、long に直す前に範囲外とする
		if (millis.abs().compareTo(BigDecimal.valueOf(ChronoUnit.MILLIS.between(MIN, MAX))) > 0) {
			return Evaluator.INVALID_NUMBER;
		}
		LocalDateTime result = dateTime.plus(millis.longValueExact(), ChronoUnit.MILLIS);
		return isInRange(result) ? new Value.DateTime(result) : Evaluator.INVALID_NUMBER;
	}

	/**
	 * 2つの日時の差を日数で返します(left - right)。時刻が違えば小数も付きます。
	 * @throws ArithmeticException MathContext の精度が0(無制限)で割り切れない場合
	 */
	static BigDecimal daysBetween(LocalDateTime left, LocalDateTime right, MathContext mc) {
		long millis = ChronoUnit.MILLIS.between(right, left);
		return BigDecimal.valueOf(millis).divide(MILLIS_PER_DAY, mc);
	}
}
