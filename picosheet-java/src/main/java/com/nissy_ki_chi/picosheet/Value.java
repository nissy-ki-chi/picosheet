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
package com.nissy_ki_chi.picosheet;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

import com.nissy_ki_chi.picosheet.internal.DateTimes;

/**
 * セルの値を表す不変(immutable)のオブジェクトです。<br>
 * CellクラスからgetValue()で値を取得した際に渡されるのもこのクラスのオブジェクトです。<br>
 * 値の種類は record の種類で表します。種類が分かっている場合は<code>asNumber()</code>などで取り出せます。
 * 空やエラーがあり得る場合は<code>switch</code>で取り出すと、種類の漏れをコンパイラが見つけられます。<br>
 * 取り出し用のメソッドは種類の変換をしません(空を0にする、など)。種類が違えば例外を投げます。
 * @author yusuke nishikawa
 *
 */

public sealed interface Value {

	/**
	 * 数値を返します。
	 * @return 数値
	 * @throws IllegalStateException 数値でない場合
	 */
	default BigDecimal asNumber() {
		if (this instanceof Numeric(BigDecimal value)) {
			return value;
		}
		throw new IllegalStateException("Not a number: " + this);
	}

	/**
	 * 文字列を返します。
	 * @return 文字列
	 * @throws IllegalStateException 文字列でない場合
	 */
	default String asText() {
		if (this instanceof Text(String value)) {
			return value;
		}
		throw new IllegalStateException("Not a text: " + this);
	}

	/**
	 * 論理値を返します。
	 * @return 論理値
	 * @throws IllegalStateException 論理値でない場合
	 */
	default boolean asBoolean() {
		if (this instanceof Bool(Boolean value)) {
			return value;
		}
		throw new IllegalStateException("Not a boolean: " + this);
	}

	/**
	 * 日時を返します。
	 * @return 日時
	 * @throws IllegalStateException 日時でない場合
	 */
	default LocalDateTime asDateTime() {
		if (this instanceof DateTime(LocalDateTime value)) {
			return value;
		}
		throw new IllegalStateException("Not a date-time: " + this);
	}

	/**
	 * エラーの種類を返します。
	 * @return エラーの種類
	 * @throws IllegalStateException エラーでない場合
	 */
	default ErrorKind asErrorKind() {
		if (this instanceof Error error) {
			return error.kind();
		}
		throw new IllegalStateException("Not an error: " + this);
	}

	/**
	 * 空を表します。
	 */
	record Empty() implements Value {
	}

	/**
	 * 数値を表します。<code>getNumber()<code>でBigDecimal型のオブジェクトを得ることができます。
	 */
	record Numeric(BigDecimal value) implements Value {
		public Numeric {
			Objects.requireNonNull(value, "Numeric value cannot be null");
		}
	}

	/**
	 * 文字列を表します。<code>getString()<code>でString型のオブジェクトを得ることができます。
	 */
	record Text(String value) implements Value {
		public Text {
			Objects.requireNonNull(value, "Text value cannot be null");
		}
	}

	/**
	 * 論理値を表します。
	 */
	record Bool(Boolean value) implements Value {
		public Bool {
			Objects.requireNonNull(value, "Bool value cannot be null");
		}
	}

	/**
	 * 日時を表します(DESIGN.md 3.12)。<br>
	 * 日付だけの値も、0時の日時として持ちます。精度はミリ秒で、タイムゾーンは持ちません。
	 * 扱える範囲は 0000-01-01T00:00:00.000 から 9999-12-31T23:59:59.999 までです。
	 */
	record DateTime(LocalDateTime value) implements Value {
		/**
		 * @throws IllegalArgumentException ミリ秒より細かい値を持つ場合や、扱える範囲の外の場合
		 */
		public DateTime {
			Objects.requireNonNull(value, "DateTime value cannot be null");
			if (value.getNano() % 1_000_000 != 0) {
				throw new IllegalArgumentException("DateTime value must not be finer than milliseconds: " + value);
			}
			if (!DateTimes.isInRange(value)) {
				throw new IllegalArgumentException("DateTime value is out of range: " + value);
			}
		}
	}

	/**
	 * エラーを表します(DESIGN.md 3.14)。<br>
	 * 種類のほかに、最初にエラーが起きたセル(元のセル)、理由、元のセルの式の中の位置を持ちます。
	 * エラーがほかのセルに伝わっても、これらは変わりません。<br>
	 * セルの値になったエラーには、いつも元のセルが入っています。
	 * 関数が<code>new Value.Error(kind)</code>で作ったエラーには、計算する側が位置と元のセルを補います。<br>
	 * <code>equals</code>と<code>hashCode</code>は種類だけで決めます(Excel と同じく、エラーは種類で区別します)。
	 * 元のセルなどを比べるときは、取り出して比べてください。
	 * @param kind エラーの種類
	 * @param origin 最初にエラーが起きたセルの完全な名前(<code>s1!a</code>、<code>s1!t#R1C2</code> など)。まだ決まっていなければ null
	 * @param message 理由。英語の短い文で、決まった文言は約束しません。null を渡すと、種類ごとの決まった文になります
	 * @param position 元のセルの式の中の位置(0始まり、DESIGN.md 3.7)。分からなければ -1
	 */
	record Error(ErrorKind kind, String origin, String message, int position) implements Value {
		/**
		 * @throws IllegalArgumentException position が -1 より小さい場合
		 */
		public Error {
			Objects.requireNonNull(kind, "Error kind cannot be null");
			if (message == null) {
				message = defaultMessage(kind);
			}
			if (position < -1) {
				throw new IllegalArgumentException("Position must be -1 or more: " + position);
			}
		}

		/**
		 * 種類だけを指定してエラーを作ります。理由は種類ごとの決まった文になります。
		 * @param kind エラーの種類
		 */
		public Error(ErrorKind kind) {
			this(kind, null, null, -1);
		}

		/**
		 * 種類と理由を指定してエラーを作ります。
		 * @param kind エラーの種類
		 * @param message 理由
		 */
		public Error(ErrorKind kind, String message) {
			this(kind, null, message, -1);
		}

		/**
		 * 種類が同じなら等しいとします。
		 */
		@Override
		public boolean equals(Object obj) {
			return obj instanceof Error other && kind == other.kind;
		}

		@Override
		public int hashCode() {
			return kind.hashCode();
		}

		private static String defaultMessage(ErrorKind kind) {
			return switch (kind) {
				case DIVIDE_BY_ZERO -> "Division by zero";
				case WRONG_VALUE -> "Wrong type of value";
				case INVALID_REFERENCE -> "Reference not found";
				case UNRECOGNIZED_NAME -> "Unrecognized name";
				case INVALID_NUMBER -> "Invalid number";
				case NOT_AVAILABLE -> "Value not available";
				case CIRCULAR_REFERENCE -> "Circular reference";
				case INVALID_FORMULA -> "Invalid formula";
				case USER_ERROR -> "Error raised by the formula";
			};
		}
	}

	/**
	 * エラーの種類です。Excel にないと書いたものを除き、Excel のエラー値と対応します。
	 */
	enum ErrorKind {
		/**
		 * 0で割った(Excel の #DIV/0!)
		 */
		DIVIDE_BY_ZERO,
		/**
		 * 演算子や関数に合わない種類の値を渡した(Excel の #VALUE!)
		 */
		WRONG_VALUE,
		/**
		 * 参照先が見つからない(Excel の #REF!)
		 */
		INVALID_REFERENCE,
		/**
		 * 名前が分からない。登録されていない関数など(Excel の #NAME?)
		 */
		UNRECOGNIZED_NAME,
		/**
		 * 数値として計算できない。0の0乗、負の数の小数乗など(Excel の #NUM!)
		 */
		INVALID_NUMBER,
		/**
		 * 値がない(Excel の #N/A)
		 */
		NOT_AVAILABLE,
		/**
		 * 循環参照している。Excel にはない(DESIGN.md 3.8)
		 */
		CIRCULAR_REFERENCE,
		/**
		 * 式を解析できなかった。Excel にはない(Excel は読めない式を入力させない)。
		 * 解析できなかった式のセルの値と、そのセルを参照したセルの値になる
		 */
		INVALID_FORMULA,
		/**
		 * 式が関数 ERROR で出した。Excel にはない。入力の誤りなどを、定義を書いた人の説明で知らせる(DESIGN.md 3.29)
		 */
		USER_ERROR
	}
}

