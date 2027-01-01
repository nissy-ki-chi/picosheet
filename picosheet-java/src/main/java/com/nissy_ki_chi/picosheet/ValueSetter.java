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
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.InvalidValuesException.Problem;

import com.nissy_ki_chi.picosheet.internal.Expr;
import com.nissy_ki_chi.picosheet.internal.Formula;
import com.nissy_ki_chi.picosheet.internal.Limits;
import com.nissy_ki_chi.picosheet.internal.RelativeAddress;
import com.nissy_ki_chi.picosheet.internal.TableInput;

/**
 * 値をまとめて入れてから、1回だけ再計算します(DESIGN.md 3.19)。<br>
 * すべての名前と値を確かめてからセルを変えるので、誤りがあればブックは何も変わりません。
 */
final class ValueSetter {

	/**
	 * 誤りの説明に書く式の長さの上限
	 */
	private static final int MAX_FORMULA_IN_MESSAGE = 40;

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
		setInput(book, values, List.of());
	}

	/**
	 * シート名を付けない名前で指定した、シートの中のセルに、値を入れます。
	 */
	static void setValues(Sheet sheet, Map<String, ?> values) {
		setValues(sheet.getBook(), values, List.of(), name -> findCell(sheet, name));
	}

	/**
	 * 完全な名前で指定したセルと、丸ごと書いたテーブルに、値を入れます。行が足りなければ、式を写しながら足します(DESIGN.md 5.14)。
	 * @param tables 丸ごと書いたテーブル。同じテーブルの列が重ならないこと
	 */
	static void setInput(Book book, Map<String, ?> values, List<TableInput> tables) {
		setValues(book, values, tables, name -> findCell(book, name));
	}

	private static void setValues(Book book, Map<String, ?> values, List<TableInput> tables, CellFinder finder) {
		// 1. すべての名前と値を確かめる。ここではセルを変えない
		List<Problem> problems = new ArrayList<>();
		Map<Cell, Value> newValues = new LinkedHashMap<>();
		Map<Cell, String> names = new LinkedHashMap<>();
		Map<Table, TablePlan> plans = planTables(book, tables, newValues, problems);
		values.forEach((name, value) -> {
			try {
				if (putInNewRow(plans.values(), name, value)) {
					return;
				}
				Cell cell = finder.find(name);
				// t#R1C1 と t#R01C1 のように、名前が違っても同じセルのことがある
				String sameCell = names.putIfAbsent(cell, name);
				if (sameCell != null) {
					throw new ProblemFound("Same cell as '" + sameCell + "'");
				}
				if (cell.getCellType() == CellType.FORMULA) {
					throw new ProblemFound(hasFormula(cell.formula()));
				}
				newValues.put(cell, toValue(value, cell.getSheet().getMathContext()));
			} catch (ProblemFound e) {
				problems.add(new Problem(name, e.getMessage()));
			}
		});
		if (!problems.isEmpty()) {
			throw new InvalidValuesException(problems);
		}

		// すべてのテーブルの分をまとめて確かめ、上限を超えるなら何も変えない
		long addedCells = 0;
		for (TablePlan plan : plans.values()) {
			addedCells += (long) (plan._rowSize - plan._oldRowSize) * plan._table.getColSize();
		}
		book.reserveCells(addedCells, 1);

		// 2. すべて入れる。写す式が新しい行も参照できるように、先にすべてのテーブルの行を足す
		Set<Cell> changed = new LinkedHashSet<>();
		for (TablePlan plan : plans.values()) {
			if (plan._rowSize > plan._oldRowSize) {
				changed.addAll(plan._table.appendRowsWithoutRecalc(plan._rowSize - plan._oldRowSize));
			}
		}
		for (TablePlan plan : plans.values()) {
			plan.fillNewRows();
		}
		newValues.forEach(Cell::putValue);
		changed.addAll(newValues.keySet());

		// 3. 入れたセルを参照しているセルを、1回だけ計算する(再計算を止めている間は何もしない)
		book.getCalculator().recalcReferencingCells(changed);
	}

	/**
	 * 1つのテーブルに入れるものと、足す行です。
	 */
	private static final class TablePlan {
		final Table _table;
		final int _oldRowSize;
		/**
		 * 行を足したあとの行数
		 */
		int _rowSize;
		/**
		 * 値を書いた列(1から)
		 */
		final Set<Integer> _inputColumns = new HashSet<>();
		/**
		 * 新しい行に写す式。列(1から)ごと
		 */
		final Map<Integer, Formula> _formulas = new LinkedHashMap<>();
		/**
		 * 新しい行に入れる値
		 */
		final List<NewValue> _newValues = new ArrayList<>();

		TablePlan(Table table) {
			this._table = table;
			this._oldRowSize = table.getRowSize();
			this._rowSize = _oldRowSize;
		}

		void fillNewRows() {
			for (int row = _oldRowSize + 1; row <= _rowSize; row++) {
				for (Map.Entry<Integer, Formula> formula : _formulas.entrySet()) {
					_table.getCell(row, formula.getKey()).putFormula(formula.getValue());
				}
			}
			for (NewValue value : _newValues) {
				_table.getCell(value.row(), value.column()).putValue(value.value());
			}
		}
	}

	private record NewValue(int row, int column, Value value) {
	}

	/**
	 * 丸ごと書いたテーブルを確かめ、足す行と写す式を決めます。すでにある行の値は newValues に入れます。
	 */
	private static Map<Table, TablePlan> planTables(Book book, List<TableInput> inputs, Map<Cell, Value> newValues,
			List<Problem> problems) {
		Map<Table, TablePlan> plans = new LinkedHashMap<>();
		Map<Table, TableInput> longest = new LinkedHashMap<>();
		for (TableInput input : inputs) {
			try {
				Table table = findTable(book, input);
				TablePlan plan = plans.computeIfAbsent(table, TablePlan::new);
				longest.merge(table, input, (a, b) -> a.rows().size() >= b.rows().size() ? a : b);
				plan._rowSize = Math.max(plan._rowSize, input.rows().size());
				planInput(plan, input, newValues, problems);
			} catch (ProblemFound e) {
				problems.add(new Problem(input.name(), e.getMessage()));
			}
		}
		for (TablePlan plan : plans.values()) {
			if (plan._rowSize > plan._oldRowSize) {
				planFormulas(plan, longest.get(plan._table).name(), problems);
			}
		}
		return plans;
	}

	private static Table findTable(Book book, TableInput input) throws ProblemFound {
		if (!book.sheetExists(input.sheetName()) || !book.getSheet(input.sheetName()).tableExists(input.tableName())) {
			throw new ProblemFound("No such table");
		}
		Table table = book.getSheet(input.sheetName()).getTable(input.tableName());
		int size = table.getColSize();
		if (input.firstColumn() > size || (!input.toLastColumn() && input.lastColumn() > size)) {
			throw new ProblemFound("The table has only " + size + " columns");
		}
		if (input.toLastColumn() && input.lastColumn() != size) {
			throw new ProblemFound("Expected " + (size - input.firstColumn() + 1) + " columns but found " + input.rows().get(0).size());
		}
		return table;
	}

	/**
	 * 式の入ったセルに値を入れようとしたことの説明です。a = 0%+1 のように、値を書いたつもりの式にも気づけるように、式も書きます。
	 */
	private static String hasFormula(Formula formula) {
		return "Cell has the formula " + quote(formula) + ", so a value cannot be put in it";
	}

	/**
	 * 説明に書く式。誤りは1行に1つなので改行は空白にし、長い式は途中で切ります。
	 */
	private static String quote(Formula formula) {
		String source = formula.source().strip().replaceAll("\\s+", " ");
		if (source.codePointCount(0, source.length()) > MAX_FORMULA_IN_MESSAGE) {
			source = source.substring(0, source.offsetByCodePoints(0, MAX_FORMULA_IN_MESSAGE)) + "...";
		}
		return "'=" + source + "'";
	}

	private static void planInput(TablePlan plan, TableInput input, Map<Cell, Value> newValues, List<Problem> problems) {
		MathContext mathContext = plan._table.getSheet().getMathContext();
		for (int column = input.firstColumn(); column <= input.lastColumn(); column++) {
			plan._inputColumns.add(column);
			boolean formulaFound = false;
			for (int row = 1; row <= Math.max(plan._oldRowSize, input.rows().size()); row++) {
				boolean written = row <= input.rows().size();
				Cell cell = row <= plan._oldRowSize ? plan._table.getCell(row, column) : null;
				if (cell != null && cell.getCellType() == CellType.FORMULA) {
					// 列の全体が式のことが多いので、列ごとに1回だけ知らせる
					if (!formulaFound) {
						problems.add(written ? new Problem(input.cellName(row, column), hasFormula(cell.formula()))
								: new Problem(input.name(), "Cannot clear " + cell.getName() + ": it has the formula " + quote(cell.formula())));
					}
					formulaFound = true;
					continue;
				}
				try {
					// 書かれていない残りの行は、空にする
					Value value = written ? toValue(input.rows().get(row - 1).get(column - input.firstColumn()), mathContext)
							: Cell.EMPTY_VALUE;
					if (cell != null) {
						newValues.put(cell, value);
					} else {
						plan._newValues.add(new NewValue(row, column, value));
					}
				} catch (ProblemFound e) {
					problems.add(new Problem(input.cellName(row, column), e.getMessage()));
				}
			}
		}
	}

	/**
	 * 新しい行に写す式を決めます。値を書いた列のほかは、最後の行の式を写します。値は写しません。
	 */
	private static void planFormulas(TablePlan plan, String inputName, List<Problem> problems) {
		for (int column = 1; column <= plan._table.getColSize(); column++) {
			Cell cell = plan._table.getCell(plan._oldRowSize, column);
			if (plan._inputColumns.contains(column) || cell.getCellType() != CellType.FORMULA) {
				continue;
			}
			for (Expr reference : cell.formula().references()) {
				String name = Formula.nameOf(reference);
				int start = plan._table.addressStart(cell, name);
				// RC3 の書き間違いとみなせる。そのまま写すと、どの行も同じ行を計算する
				if (start >= 0 && RelativeAddress.isFixedAt(name.substring(start), plan._oldRowSize)) {
					problems.add(new Problem(inputName, "Cannot copy the formula of " + cell.getName() + " to new rows: '" + name
							+ "' always means row " + plan._oldRowSize + "; write 'RC' for the same row"));
					break;
				}
			}
			plan._formulas.put(column, cell.formula());
		}
	}

	private static final Pattern TABLE_CELL = Pattern.compile("([^!]+)!([^!#]+#)R([0-9]{1,9})C([0-9]{1,9})");

	/**
	 * 名前が、これから足す行のセルを指すなら、入れる値に加えます。
	 * @return これから足す行のセルなら true
	 */
	private static boolean putInNewRow(Collection<TablePlan> plans, String name, Object value) throws ProblemFound {
		if (plans.isEmpty()) {
			return false;
		}
		Matcher matcher = TABLE_CELL.matcher(name);
		if (!matcher.matches()) {
			return false;
		}
		int row = Integer.parseInt(matcher.group(3));
		int column = Integer.parseInt(matcher.group(4));
		for (TablePlan plan : plans) {
			Table table = plan._table;
			if (!table.getFullyQualifiedName().equals(matcher.group(1) + "!" + matcher.group(2))
					|| row <= plan._oldRowSize || row > plan._rowSize || column < 1 || column > table.getColSize()) {
				continue;
			}
			if (plan._formulas.containsKey(column)) {
				throw new ProblemFound(hasFormula(plan._formulas.get(column)));
			}
			plan._newValues.add(new NewValue(row, column, toValue(value, table.getSheet().getMathContext())));
			return true;
		}
		return false;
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
