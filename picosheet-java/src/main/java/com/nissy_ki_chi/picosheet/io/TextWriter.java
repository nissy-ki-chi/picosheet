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
package com.nissy_ki_chi.picosheet.io;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Group;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.internal.DateTimes;
import com.nissy_ki_chi.picosheet.internal.Formula;
import com.nissy_ki_chi.picosheet.internal.FormulaParser;
import com.nissy_ki_chi.picosheet.io.TextWriteException.Problem;

/**
 * ブックを、{@link TextReader} で読めるテキスト形式(<code>.psheet</code>)の定義にします(DESIGN.md 5.12)。
 * <pre>
 * book quote
 *
 * sheet main [precision = 10, rounding = HALF_UP]
 * price = 1200 [label = "単価"]
 * total = price * 3
 * items@ = price, total
 * rates# =
 *   | 0.08 | "食品" |
 *   | 0.10 | "その他" |
 * </pre>
 * シートは名前の順に書きます。シートの中はセル、グループ、テーブルの順で、それぞれ名前の順です。
 * 読み込んだ定義の順番とコメントは残りません。<br>
 * 式は元の文字列のまま、式でないセルは今の値を書きます。属性は、既定値と違うものだけを書きます。<br>
 * 参照先がない式や、登録されていない関数を使う式も書きます。それを読み直すには、{@link TextReader#keepFormulaErrors(boolean)} が必要です。
 */
public class TextWriter {

	/**
	 * オブジェクトを作成します。
	 */
	public TextWriter() {
	}

	/**
	 * ブックをテキスト形式の定義にします。ファイルに書くときは UTF-8 にしてください。
	 * @param book 書き出すブック
	 * @return 定義の文字列。改行は <code>\n</code>
	 * @throws TextWriteException テキスト形式では書けないものがある場合。書けないものをすべて持ちます
	 */
	public String write(Book book) throws TextWriteException {
		return new Output().write(book);
	}

	/**
	 * 1回の書き出しです。
	 */
	private static final class Output {

		private final StringBuilder _text = new StringBuilder();
		private final List<Problem> _problems = new ArrayList<>();

		String write(Book book) throws TextWriteException {
			List<String> attributes = new ArrayList<>();
			addLabel(attributes, book.getName(), book.getLabel());
			_text.append("book ").append(book.getName()).append(attributes(" ", attributes)).append('\n');
			sorted(book.getSheets(), Sheet::getName).forEach(this::writeSheet);
			if (!_problems.isEmpty()) {
				throw new TextWriteException(_problems);
			}
			return _text.toString();
		}

		private void writeSheet(Sheet sheet) {
			MathContext mc = sheet.getMathContext();
			List<String> attributes = new ArrayList<>();
			if (mc.getPrecision() != Sheet.DEFAULT_MATH_CONTEXT.getPrecision()) {
				attributes.add("precision = " + mc.getPrecision());
			}
			if (mc.getRoundingMode() == RoundingMode.UNNECESSARY) {
				addProblem(sheet.getName(), "Rounding mode UNNECESSARY cannot be written");
			} else if (mc.getRoundingMode() != Sheet.DEFAULT_MATH_CONTEXT.getRoundingMode()) {
				attributes.add("rounding = " + mc.getRoundingMode().name());
			}
			addLabel(attributes, sheet.getName(), sheet.getLabel());
			_text.append("\nsheet ").append(sheet.getName()).append(attributes(" ", attributes)).append('\n');

			sorted(sheet.getCells(), Cell::getName).forEach(this::writeCell);
			sorted(sheet.getGroups(), Group::getName).forEach(group -> writeGroup(sheet, group));
			sorted(sheet.getTables(), Table::getName).forEach(this::writeTable);
		}

		private void writeCell(Cell cell) {
			String name = cell.getName();
			if (name.equalsIgnoreCase("TRUE") || name.equalsIgnoreCase("FALSE")) {
				addProblem(cell.getFullyQualifiedName(), "'" + name + "' cannot be used as a cell name");
			}
			List<String> attributes = new ArrayList<>();
			String content = content(cell);
			addLabel(attributes, cell.getFullyQualifiedName(), cell.getLabel());
			_text.append(name).append(content.isEmpty() ? " =" : " = ").append(content)
					.append(attributes(" ", attributes)).append('\n');
		}

		private void writeGroup(Sheet sheet, Group group) {
			List<String> members = new ArrayList<>();
			for (Cell cell : sorted(group.getCells(), Cell::getName)) {
				if (!isInSheet(sheet, cell)) {
					// セルを消しても、グループには残っている
					addProblem(group.getFullyQualifiedName(), "Cell '" + cell.getName() + "' no longer exists in the sheet");
				}
				members.add(cell.getName());
			}
			List<String> attributes = new ArrayList<>();
			addLabel(attributes, group.getFullyQualifiedName(), group.getLabel());
			_text.append(group.getName()).append(members.isEmpty() ? " =" : " = ").append(String.join(", ", members))
					.append(attributes(" ", attributes)).append('\n');
		}

		private static boolean isInSheet(Sheet sheet, Cell cell) {
			try {
				return sheet.getCell(cell.getName()) == cell;
			} catch (ReferenceNotFoundException e) {
				return false;
			}
		}

		private void writeTable(Table table) {
			_text.append(table.getName()).append(" =\n");
			for (int row = 1; row <= table.getRowSize(); row++) {
				_text.append("  |");
				for (int column = 1; column <= table.getColSize(); column++) {
					String content = content(table.getCell(row, column));
					_text.append(content.isEmpty() ? " |" : " " + content + " |");
				}
				_text.append('\n');
			}
			List<String> attributes = new ArrayList<>();
			addLabel(attributes, table.getFullyQualifiedName(), table.getLabel());
			if (!attributes.isEmpty()) {
				_text.append(attributes("  ", attributes)).append('\n');
			}
		}

		// ---- 値と式 ----

		/**
		 * セルの値か式を、= の右に書く形にします。空なら空の文字列を返します。
		 */
		private String content(Cell cell) {
			if (cell.getCellType() == Cell.CellType.FORMULA) {
				// 先頭の = は書かない
				return formula(cell, cell.getFormula().substring(1));
			}
			return switch (cell.getValue()) {
				case Value.Empty empty -> "";
				case Value.Numeric numeric -> number(cell, numeric.value());
				case Value.Text text -> string(cell.getFullyQualifiedName(), "Text", text.value());
				case Value.Bool bool -> bool.value() ? "TRUE" : "FALSE";
				case Value.DateTime dateTime -> dateTime(dateTime.value());
				case Value.Error error -> throw new AssertionError("Not an input value: " + error);
			};
		}

		private String number(Cell cell, BigDecimal number) {
			MathContext mc = cell.getSheet().getMathContext();
			// 値を入れたあとで有効桁数を減らすと、読み直したときに丸められて値が変わる
			if (mc.getRoundingMode() != RoundingMode.UNNECESSARY && number.round(mc).compareTo(number) != 0) {
				addProblem(cell.getFullyQualifiedName(),
						"The number has more digits than the precision of the sheet (" + mc.getPrecision() + ")");
			}
			return number.toPlainString();
		}

		private static String dateTime(LocalDateTime dateTime) {
			if (dateTime.toLocalTime().equals(LocalTime.MIDNIGHT)) {
				return "DATE \"" + DateTimes.format(dateTime).substring(0, "YYYY-MM-DD".length()) + "\"";
			}
			return "DATETIME \"" + DateTimes.format(dateTime) + "\"";
		}

		/**
		 * 式を1行にします。値として読まれる式(5 など)は、括弧で囲んで式のままにします。
		 */
		private String formula(Cell cell, String original) {
			String name = cell.getFullyQualifiedName();
			if (FormulaParser.makeFormula(original) instanceof Formula.Invalid invalid) {
				addProblem(name, "Invalid formula: " + invalid.message());
				return "";
			}
			StringBuilder sb = new StringBuilder(original);
			boolean quoted = false;
			for (int i = 0; i < sb.length(); i++) {
				char c = sb.charAt(i);
				if (c == '"') {
					quoted = !quoted;
				} else if (!quoted && isLineBreak(c)) {
					sb.setCharAt(i, ' ');
				}
			}
			String source = sb.toString().strip();
			// 残っている改行は、文字列の中のもの
			checkText(name, "Text in the formula", source);
			return TextReader.literalOf(source, FormulaParser.makeFormula(source)) == null ? source : "(" + source + ")";
		}

		// ---- 文字列と属性 ----

		private void addLabel(List<String> attributes, String name, String label) {
			// setLabel(null) で、セルのラベルは null にもなる
			if (label != null && !label.isEmpty()) {
				attributes.add("label = " + string(name, "Label", label));
			}
		}

		/**
		 * 属性がなければ空の文字列を、あれば前に prefix を付けて返します。
		 */
		private static String attributes(String prefix, List<String> attributes) {
			return attributes.isEmpty() ? "" : prefix + "[" + String.join(", ", attributes) + "]";
		}

		/**
		 * 文字列のリテラルにします。
		 * @param name 文字列を持つものの名前
		 * @param target 誤りの説明に使う、文字列の種類
		 */
		private String string(String name, String target, String text) {
			checkText(name, target, text);
			return "\"" + text.replace("\"", "\"\"") + "\"";
		}

		private void checkText(String name, String target, String text) {
			if (text.chars().anyMatch(Output::isLineBreak)) {
				addProblem(name, target + " contains a line break");
			}
			if (text.codePoints().anyMatch(c -> Character.MIN_SURROGATE <= c && c <= Character.MAX_SURROGATE)) {
				// UTF-8 のファイルに書くと、別の文字に変わってしまう
				addProblem(name, target + " contains an unpaired surrogate");
			}
		}

		private static boolean isLineBreak(int c) {
			return c == '\n' || c == '\r';
		}

		private void addProblem(String name, String message) {
			_problems.add(new Problem(name, message));
		}

		/**
		 * 書き出すたびに並びが変わらないように、名前の順に並べます。
		 */
		private static <T> List<T> sorted(Collection<T> items, Function<T, String> name) {
			return items.stream().sorted(Comparator.comparing(name)).toList();
		}
	}

}
