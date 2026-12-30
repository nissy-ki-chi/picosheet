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
import java.util.Optional;
import java.util.function.Predicate;

import com.nissy_ki_chi.picosheet.Value;

/**
 * SUMIF と COUNTIF の条件です。動きは Excel で確かめたものに合わせます(EXCEL_COMPATIBILITY.md 3章)。
 */
final class Criteria {

	private Criteria() {
	}

	/**
	 * 条件の値から、セルの値が合うかを調べるものを作ります。<br>
	 * 文字列なら、先頭の比較演算子と残りに分けます。残りは、数値・論理値・日時として読めればその型で比べます。
	 *
	 * @param criteria 条件。エラーは渡さないでください
	 */
	static Predicate<Value> of(Value criteria) {
		if (criteria instanceof Value.Empty) {
			// 条件のセルが空なら 0 と同じ(Excel と同じ)
			return equalTo(Evaluator.ZERO);
		}
		if (!(criteria instanceof Value.Text(String text))) {
			return equalTo(criteria);
		}
		String operator = operatorOf(text);
		String rest = text.substring(operator.length());
		if (rest.isEmpty()) {
			return switch (operator) {
				case "" -> value -> value instanceof Value.Empty || value instanceof Value.Text(String t) && t.isEmpty();
				case "=" -> value -> value instanceof Value.Empty;
				case "<>" -> value -> !(value instanceof Value.Empty);
				default -> value -> false;
			};
		}
		Value operand = operandOf(rest);
		return switch (operator) {
			case "", "=" -> equalTo(operand);
			case "<>" -> notEqualTo(operand);
			case "<" -> value -> sameType(value, operand) && Evaluator.compare(value, operand) < 0;
			case "<=" -> value -> sameType(value, operand) && Evaluator.compare(value, operand) <= 0;
			case ">" -> value -> sameType(value, operand) && Evaluator.compare(value, operand) > 0;
			case ">=" -> value -> sameType(value, operand) && Evaluator.compare(value, operand) >= 0;
			default -> throw new AssertionError("Unexpected operator: " + operator);
		};
	}

	private static String operatorOf(String text) {
		for (String operator : new String[] { "<>", "<=", ">=", "<", ">", "=" }) {
			if (text.startsWith(operator)) {
				return operator;
			}
		}
		return "";
	}

	private static Value operandOf(String text) {
		if (Evaluator.parseNumber(text) instanceof Value.Numeric number) {
			return number;
		}
		if (text.equalsIgnoreCase("TRUE") || text.equalsIgnoreCase("FALSE")) {
			return new Value.Bool(text.equalsIgnoreCase("TRUE"));
		}
		// ">="&d と書くと、日時は ISO 8601 の形の文字列になる
		Optional<LocalDateTime> dateTime = DateTimes.parse(text);
		return dateTime.isPresent() ? new Value.DateTime(dateTime.get()) : new Value.Text(text);
	}

	/**
	 * 数値と日時の条件には、同じ数値・日時として読める文字列のセルも合います。
	 */
	private static Predicate<Value> equalTo(Value operand) {
		return switch (operand) {
			case Value.Text(String pattern) -> matching(pattern);
			case Value.Numeric(BigDecimal n) -> value -> sameValue(value, operand)
					|| value instanceof Value.Text(String t) && sameValue(Evaluator.parseNumber(t), operand);
			case Value.DateTime(LocalDateTime d) -> value -> sameValue(value, operand)
					|| value instanceof Value.Text(String t) && DateTimes.parse(t).filter(d::equals).isPresent();
			default -> value -> sameValue(value, operand);
		};
	}

	/**
	 * equalTo の逆ではありません。数値の 10 を除く条件 "<>10" には、文字列の "10" も合います(Excel と同じ)。
	 * 空のセルとエラーも合います。
	 */
	private static Predicate<Value> notEqualTo(Value operand) {
		return operand instanceof Value.Text(String pattern) ? matching(pattern).negate() : value -> !sameValue(value, operand);
	}

	private static Predicate<Value> matching(String pattern) {
		TextPattern textPattern = new TextPattern(pattern);
		return value -> value instanceof Value.Text(String t) && textPattern.matches(t);
	}

	private static boolean sameValue(Value value, Value operand) {
		return sameType(value, operand) && Evaluator.compare(value, operand) == 0;
	}

	private static boolean sameType(Value value, Value operand) {
		return value.getClass() == operand.getClass();
	}

}
