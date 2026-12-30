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
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Predicate;

import com.nissy_ki_chi.picosheet.Argument;
import com.nissy_ki_chi.picosheet.FunctionContext;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

/**
 * 表の検索をする関数(VLOOKUP、MATCH、INDEX)です。<br>
 * どれも引数のエラーを受け取り、結果に関係のないセルのエラーを無視します。
 */
final class LookupFunctions {

	private static final Value.Error NOT_FOUND = new Value.Error(ErrorKind.NOT_AVAILABLE, "Lookup value not found");

	private static final Value.Error WHOLE_RANGE = new Value.Error(ErrorKind.WRONG_VALUE,
			"INDEX cannot return a whole row or column");

	private LookupFunctions() {
	}

	/**
	 * VLOOKUP(値, 表, 列番号, [近似一致])<br>
	 * 近似一致を省くと TRUE です。列番号は、行が見つかってから確かめます(Excel と同じ)。
	 */
	static Value vlookup(List<Argument> args, FunctionContext context) {
		Value key = valueAt(args, 0);
		if (key instanceof Value.Error) {
			return key;
		}
		Argument.Area table = (Argument.Area) args.get(1);
		Value column = Evaluator.toNumeric(valueAt(args, 2));
		if (!(column instanceof Value.Numeric(BigDecimal c))) {
			return column;
		}
		Value approximate = args.size() > 3 ? Evaluator.toBool(valueAt(args, 3)) : new Value.Bool(true);
		if (!(approximate instanceof Value.Bool(Boolean isApproximate))) {
			return approximate;
		}
		IntFunction<Value> firstColumn = row -> table.get(row, 1);
		Value found = isApproximate ? nearest(key, firstColumn, table.rows(), 1) : exact(key, firstColumn, table.rows());
		if (!(found instanceof Value.Numeric(BigDecimal row))) {
			return found;
		}
		if (c.compareTo(BigDecimal.ONE) < 0) {
			return new Value.Error(ErrorKind.WRONG_VALUE, "Column number must be 1 or more");
		}
		if (c.compareTo(BigDecimal.valueOf(table.columns() + 1L)) >= 0) {
			return outside("Column", table.columns());
		}
		return table.get(row.intValueExact(), c.intValue());
	}

	/**
	 * MATCH(値, 範囲, [方法])<br>
	 * 範囲は1行か1列です。方法は、正なら昇順の近似一致(省いたとき)、0 なら完全一致、負なら降順の近似一致です。
	 */
	static Value match(List<Argument> args, FunctionContext context) {
		Value key = valueAt(args, 0);
		if (key instanceof Value.Error) {
			return key;
		}
		Argument.Area area = (Argument.Area) args.get(1);
		Value type = args.size() > 2 ? Evaluator.toNumeric(valueAt(args, 2)) : Evaluator.ONE;
		if (!(type instanceof Value.Numeric(BigDecimal t))) {
			return type;
		}
		if (area.rows() > 1 && area.columns() > 1) {
			return new Value.Error(ErrorKind.NOT_AVAILABLE, "MATCH needs a single row or column");
		}
		IntFunction<Value> values = area.rows() == 1 ? i -> area.get(1, i) : i -> area.get(i, 1);
		int size = Math.max(area.rows(), area.columns());
		return t.signum() == 0 ? exact(key, values, size) : nearest(key, values, size, t.signum());
	}

	/**
	 * INDEX(表, 行番号, [列番号])<br>
	 * 1行か1列の表なら、番号は1つで足ります。0 は行や列の全体を表すので、それが1つのセルのときだけ使えます。
	 */
	static Value index(List<Argument> args, FunctionContext context) {
		Argument.Area table = (Argument.Area) args.get(0);
		Value first = Evaluator.toNumeric(valueAt(args, 1));
		if (!(first instanceof Value.Numeric(BigDecimal row))) {
			return first;
		}
		BigDecimal column = BigDecimal.ONE;
		if (args.size() > 2) {
			Value second = Evaluator.toNumeric(valueAt(args, 2));
			if (!(second instanceof Value.Numeric(BigDecimal n))) {
				return second;
			}
			column = n;
		} else if (table.rows() == 1) {
			column = row;
			row = BigDecimal.ONE;
		} else if (table.columns() > 1) {
			return new Value.Error(ErrorKind.INVALID_REFERENCE, "INDEX needs a column number for this range");
		}
		Value.Error error = checkIndex("Row", row, table.rows());
		if (error == null) {
			error = checkIndex("Column", column, table.columns());
		}
		if (error != null) {
			return error;
		}
		// ここで1より小さいのは、1つしかない行や列の全体を表す 0 だけ
		return table.get(Math.max(1, row.intValue()), Math.max(1, column.intValue()));
	}

	/**
	 * 番号が使えなければエラーを、使えれば null を返します。小数部分は切り捨てて考えます。
	 */
	private static Value.Error checkIndex(String name, BigDecimal index, int size) {
		if (index.compareTo(BigDecimal.ONE.negate()) <= 0) {
			return new Value.Error(ErrorKind.WRONG_VALUE, name + " number cannot be negative");
		}
		if (index.compareTo(BigDecimal.ONE) < 0) {
			return size == 1 ? null : WHOLE_RANGE;
		}
		return index.compareTo(BigDecimal.valueOf(size + 1L)) >= 0 ? outside(name, size) : null;
	}

	private static Value.Error outside(String name, int size) {
		return new Value.Error(ErrorKind.INVALID_REFERENCE, name + " number is outside the range (1 to " + size + ")");
	}

	private static Value valueAt(List<Argument> args, int index) {
		return ((Argument.Single) args.get(index)).value();
	}

	/**
	 * 同じ型で同じ値の、最初の位置(1から)を返します。文字列にはワイルドカードを使えます。
	 */
	private static Value exact(Value key, IntFunction<Value> values, int size) {
		Value target = keyOf(key);
		Predicate<Value> same;
		if (target instanceof Value.Text(String text)) {
			TextPattern pattern = new TextPattern(text);
			same = value -> value instanceof Value.Text(String t) && pattern.matches(t);
		} else {
			same = value -> value.getClass() == target.getClass() && Evaluator.compare(value, target) == 0;
		}
		for (int i = 1; i <= size; i++) {
			if (same.test(values.apply(i))) {
				return position(i);
			}
		}
		return NOT_FOUND;
	}

	/**
	 * 並んでいる値から、最も近い値の位置(1から)を返します。<br>
	 * 同じ型の値だけを見ます。並んでいなければ、Excel は誤った値を返すことがあるので、#VALUE! にします
	 * (EXCEL_COMPATIBILITY.md 1.2)。どの値を探しても同じ結果になるように、見つかっても最後まで確かめます。
	 *
	 * @param order 昇順なら 1(key 以下で最後のもの)、降順なら -1(key と同じ最初のもの、なければ key 以上で最後のもの)
	 */
	private static Value nearest(Value key, IntFunction<Value> values, int size, int order) {
		Value target = keyOf(key);
		Value previous = null;
		int found = 0;
		boolean foundSame = false;
		for (int i = 1; i <= size; i++) {
			Value value = values.apply(i);
			if (value.getClass() != target.getClass()) {
				continue;
			}
			if (previous != null && Evaluator.compare(value, previous) * order < 0) {
				return new Value.Error(ErrorKind.WRONG_VALUE, "Lookup range is not in "
						+ (order > 0 ? "ascending" : "descending") + " order at position " + i);
			}
			previous = value;
			int c = Evaluator.compare(value, target) * order;
			if (c <= 0 && !(order < 0 && foundSame)) {
				found = i;
				foundSame = c == 0;
			}
		}
		return found == 0 ? NOT_FOUND : position(found);
	}

	/**
	 * 空のセルを探すと 0 を探します(Excel と同じ)。
	 */
	private static Value keyOf(Value key) {
		return key instanceof Value.Empty ? Evaluator.ZERO : key;
	}

	private static Value position(int position) {
		return new Value.Numeric(BigDecimal.valueOf(position));
	}

}
