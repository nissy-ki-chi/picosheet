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
import java.math.BigInteger;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.InvalidValuesException.Problem;

import com.nissy_ki_chi.picosheet.internal.Limits;

/**
 * 値をまとめて入れてから、1回だけ再計算します(DESIGN.md 3.19)。<br>
 * すべての名前と値を確かめてからセルを変えるので、誤りがあればブックは何も変わりません。
 */
final class ValueSetter {

	/**
	 * 名前か値の誤りを1つ見つけたことを知らせる例外です。クラスの外には出しません。
	 */
	private static final class ProblemFound extends Exception {
		private static final long serialVersionUID = 1L;

		ProblemFound(String message) {
			super(message, null, false, false);
		}
	}

	private interface CellFinder {
		Cell find(String name) throws ProblemFound;
	}

	private ValueSetter() {
	}

	/**
	 * 完全な名前(シート名!セル名)で指定したセルに、値を入れます。
	 */
	static void setValues(Book book, Map<String, ?> values) {
		setValues(book, values, name -> findCell(book, name));
	}

	/**
	 * シート名を付けない名前で指定した、シートの中のセルに、値を入れます。
	 */
	static void setValues(Sheet sheet, Map<String, ?> values) {
		setValues(sheet.getBook(), values, name -> findCell(sheet, name));
	}

	private static void setValues(Book book, Map<String, ?> values, CellFinder finder) {
		// 1. すべての名前と値を確かめる。ここではセルを変えない
		List<Problem> problems = new ArrayList<>();
		Map<Cell, Value> newValues = new LinkedHashMap<>();
		Map<Cell, String> names = new LinkedHashMap<>();
		values.forEach((name, value) -> {
			try {
				Cell cell = finder.find(name);
				// t#R1C1 と t#R01C1 のように、名前が違っても同じセルのことがある
				String sameCell = names.putIfAbsent(cell, name);
				if (sameCell != null) {
					throw new ProblemFound("Same cell as '" + sameCell + "'");
				}
				if (cell.getCellType() == CellType.FORMULA) {
					throw new ProblemFound("Cell has a formula");
				}
				newValues.put(cell, toValue(value, cell.getSheet().getMathContext()));
			} catch (ProblemFound e) {
				problems.add(new Problem(name, e.getMessage()));
			}
		});
		if (!problems.isEmpty()) {
			throw new InvalidValuesException(problems);
		}

		// 2. すべて入れる
		newValues.forEach(Cell::putValue);

		// 3. 入れたセルを参照しているセルを、1回だけ計算する(再計算を止めている間は何もしない)
		book.getCalculator().calc(newValues.keySet());
	}

	private static Cell findCell(Book book, String name) throws ProblemFound {
		int separator = name == null ? -1 : name.indexOf('!');
		if (separator < 0) {
			throw new ProblemFound("Cell name must be fully qualified (sheet!cell)");
		}
		String sheetName = name.substring(0, separator);
		if (!book.sheetExists(sheetName)) {
			throw new ProblemFound("No such sheet '" + sheetName + "'");
		}
		return findCell(book.getSheet(sheetName), name.substring(separator + 1));
	}

	private static Cell findCell(Sheet sheet, String name) throws ProblemFound {
		if (name == null || name.contains("!")) {
			throw new ProblemFound("Cell name must not have a sheet name here");
		}
		try {
			return sheet.getCell(name);
		} catch (ReferenceNotFoundException | IllegalArgumentException e) {
			// テーブルの行番号・列番号が大きすぎて int で読めないときは IllegalArgumentException になる
			throw new ProblemFound("No such cell");
		}
	}

	/**
	 * 渡された値を、セルに入れる値にします。文字列から型を推測しません。
	 */
	private static Value toValue(Object value, MathContext mathContext) throws ProblemFound {
		try {
			return switch (value) {
				case null -> Cell.EMPTY_VALUE;
				case Value.Error error -> throw new ProblemFound("Cannot set an error value");
				case Value.Numeric(BigDecimal number) -> numeric(number, mathContext);
				case Value other -> other;
				case BigDecimal number -> numeric(number, mathContext);
				case BigInteger number -> numeric(new BigDecimal(number), mathContext);
				case Byte number -> numeric(BigDecimal.valueOf(number), mathContext);
				case Short number -> numeric(BigDecimal.valueOf(number), mathContext);
				case Integer number -> numeric(BigDecimal.valueOf(number), mathContext);
				case Long number -> numeric(BigDecimal.valueOf(number), mathContext);
				case Float number -> numeric(number.doubleValue(), mathContext);
				case Double number -> numeric(number.doubleValue(), mathContext);
				case String text -> new Value.Text(text);
				case Boolean bool -> new Value.Bool(bool);
				case LocalDate date -> new Value.DateTime(date.atStartOfDay());
				case LocalDateTime dateTime -> new Value.DateTime(dateTime.truncatedTo(ChronoUnit.MILLIS));
				default -> throw new ProblemFound("Unsupported type: " + value.getClass().getName());
			};
		} catch (IllegalArgumentException | ArithmeticException e) {
			// 範囲の外の日時や、RoundingMode.UNNECESSARY のシートで丸めが要る数値
			throw new ProblemFound(e.getMessage());
		}
	}

	private static Value numeric(double number, MathContext mathContext) throws ProblemFound {
		if (Double.isNaN(number) || Double.isInfinite(number)) {
			throw new ProblemFound("Not a finite number: " + number);
		}
		return numeric(BigDecimal.valueOf(number), mathContext);
	}

	private static Value numeric(BigDecimal number, MathContext mathContext) {
		return new Value.Numeric(Limits.checkNumber(number.round(mathContext)));
	}

}
