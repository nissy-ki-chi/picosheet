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

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Group;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.TableCell;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.internal.DateTimes;

/**
 * ブックを、{@link XMLReader} で元に戻せる XML にします(DESIGN.md 5.13)。
 * <pre>
 * &lt;book name="quote" formatVersion="1" label="見積もり"&gt;
 *   &lt;sheet name="main" precision="16" roundingMode="HALF_EVEN"&gt;
 *     &lt;cell name="price" type="num" label="単価"&gt;1200&lt;/cell&gt;
 *     &lt;cell name="total" type="formula"&gt;=price*3&lt;/cell&gt;
 *     &lt;table name="rates#" row="1" col="2"&gt;
 *       &lt;row num="1"&gt;
 *         &lt;col num="1" type="num"&gt;0.08&lt;/col&gt;
 *       &lt;/row&gt;
 *     &lt;/table&gt;
 *     &lt;group name="items@"&gt;
 *       &lt;cell name="price"/&gt;
 *     &lt;/group&gt;
 *   &lt;/sheet&gt;
 * &lt;/book&gt;
 * </pre>
 * 利用者がブックに設定したものは、関数を除いてすべて書きます。式は元の文字列のまま、式でないセルは今の値を書きます。
 * 式の計算結果は書きません。<br>
 * シートは名前の順に書きます。シートの中はセル、テーブル、グループの順で、それぞれ名前の順です。
 * グループの中のセルは、並べ替えずに書きます。<br>
 * テーブルの中の空のセルは書きません。
 */
public class XMLWriter {

	/**
	 * 書き出す XML の形の版。後方互換でない変更をしたときだけ上げる(DESIGN.md 5.13)
	 */
	static final int FORMAT_VERSION = 1;

	/**
	 * オブジェクトを作成します。
	 */
	public XMLWriter() {
	}

	/**
	 * ブックを XML にします。ファイルに書くときは UTF-8 にしてください。
	 * @param book 書き出すブック
	 * @return XML の文字列。改行は <code>\n</code>
	 */
	public String write(Book book) {
		return new Output().write(book);
	}

	/**
	 * 1回の書き出しです。
	 */
	private static final class Output {

		private final StringBuilder _xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");

		String write(Book book) {
			_xml.append("<book");
			attribute("name", book.getName());
			attribute("formatVersion", FORMAT_VERSION);
			label(book.getLabel(), "");
			_xml.append(">\n");
			sorted(book.getSheets(), Sheet::getName).forEach(this::writeSheet);
			return _xml.append("</book>\n").toString();
		}

		private void writeSheet(Sheet sheet) {
			_xml.append("  <sheet");
			attribute("name", sheet.getName());
			// 既定値が変わっても同じブックに戻るように、いつも書く
			attribute("precision", sheet.getMathContext().getPrecision());
			attribute("roundingMode", sheet.getMathContext().getRoundingMode().name());
			label(sheet.getLabel(), "");
			_xml.append(">\n");
			for (Cell cell : plainCells(sheet)) {
				_xml.append("    <cell");
				attribute("name", cell.getName());
				content("cell", cell);
			}
			sorted(sheet.getTables(), Table::getName).forEach(this::writeTable);
			sorted(sheet.getGroups(), Group::getName).forEach(this::writeGroup);
			_xml.append("  </sheet>\n");
		}

		private void writeTable(Table table) {
			_xml.append("    <table");
			attribute("name", table.getName());
			attribute("row", table.getRowSize());
			attribute("col", table.getColSize());
			label(table.getLabel(), "");
			_xml.append(">\n");
			for (int row = 1; row <= table.getRowSize(); row++) {
				boolean opened = false;
				for (int column = 1; column <= table.getColSize(); column++) {
					Cell cell = table.getCell(row, column);
					if (cell.getCellType() == Cell.CellType.EMPTY) {
						continue;
					}
					if (!opened) {
						_xml.append("      <row");
						attribute("num", row);
						_xml.append(">\n");
						opened = true;
					}
					_xml.append("        <col");
					attribute("num", column);
					content("col", cell);
				}
				if (opened) {
					_xml.append("      </row>\n");
				}
			}
			_xml.append("    </table>\n");
		}

		private void writeGroup(Group group) {
			_xml.append("    <group");
			attribute("name", group.getName());
			label(group.getLabel(), "");
			_xml.append(">\n");
			// どのセルのエラーが伝わるかは順番で決まるので、並べ替えない
			for (Cell cell : group.getCells()) {
				_xml.append("      <cell");
				attribute("name", cell.getName());
				_xml.append("/>\n");
			}
			_xml.append("    </group>\n");
		}

		/**
		 * 型とラベルの属性と、セルの中身を書いて、要素を閉じます。
		 */
		private void content(String element, Cell cell) {
			String type;
			String text;
			if (cell.getCellType() == Cell.CellType.FORMULA) {
				type = "formula";
				text = cell.getFormula();
			} else {
				switch (cell.getValue()) {
					case Value.Empty empty -> {
						type = "empty";
						text = "";
					}
					case Value.Numeric numeric -> {
						type = "num";
						// 桁の持ち方(1E+3 と 1000)も元に戻るように、toPlainString() は使わない
						text = numeric.value().toString();
					}
					case Value.Text string -> {
						type = "str";
						text = string.value();
					}
					case Value.Bool bool -> {
						type = "bool";
						text = bool.value().toString();
					}
					case Value.DateTime dateTime -> {
						type = "date";
						text = DateTimes.format(dateTime.value());
					}
					case Value.Error error -> throw new AssertionError("Not an input value: " + error);
				}
			}
			attribute("type", type);
			String escaped = label(cell.getLabel(), text);
			if (escaped.isEmpty()) {
				_xml.append("/>\n");
			} else {
				_xml.append('>');
				text(escaped, false);
				_xml.append("</").append(element).append(">\n");
			}
		}

		// ---- 属性と文字 ----

		private void attribute(String name, int value) {
			attribute(name, Integer.toString(value));
		}

		private void attribute(String name, String value) {
			_xml.append(' ').append(name).append("=\"");
			text(value, true);
			_xml.append('"');
		}

		/**
		 * ラベルがあれば書きます。ラベルか中身に XML で表せない文字があれば、<code>escaped="true"</code> も書きます。
		 * @param label ラベル。テーブルの中のセルでは null
		 * @param content 同じ要素の中身
		 * @return 書くべき中身
		 */
		private String label(String label, String content) {
			// setLabel(null) で、セルのラベルは null にもなる
			String text = label == null ? "" : label;
			boolean escaped = XmlEscapes.isNeeded(text) || XmlEscapes.isNeeded(content);
			if (!text.isEmpty()) {
				attribute("label", escaped ? XmlEscapes.escape(text) : text);
			}
			if (escaped) {
				attribute("escaped", "true");
			}
			return escaped ? XmlEscapes.escape(content) : content;
		}

		/**
		 * XML の文字にします。読むときに変えられる改行などは、文字参照にします。
		 */
		private void text(String text, boolean inAttribute) {
			for (int i = 0; i < text.length(); i++) {
				char c = text.charAt(i);
				switch (c) {
					case '&' -> _xml.append("&amp;");
					case '<' -> _xml.append("&lt;");
					case '>' -> _xml.append("&gt;");
					case '"' -> _xml.append(inAttribute ? "&quot;" : "\"");
					case '\n', '\t' -> {
						// 属性の中では、読むときに空白に変えられる
						if (inAttribute) {
							reference(c);
						} else {
							_xml.append(c);
						}
					}
					default -> {
						if (c < 0x20 || (0x7F <= c && c <= 0x9F)) {
							reference(c);
						} else {
							_xml.append(c);
						}
					}
				}
			}
		}

		private void reference(char c) {
			_xml.append("&#").append((int) c).append(';');
		}

		/**
		 * テーブルの中を除いた、シートのセルを名前の順に返します。テーブルの中のセルは、テーブルとして書きます。
		 */
		private static List<Cell> plainCells(Sheet sheet) {
			return sheet.getCells().stream().filter(cell -> !(cell instanceof TableCell)).toList();
		}

		/**
		 * 書き出すたびに並びが変わらないように、名前の順に並べます。
		 */
		private static <T> List<T> sorted(Collection<T> items, Function<T, String> name) {
			return items.stream().sorted(Comparator.comparing(name)).toList();
		}
	}

}
