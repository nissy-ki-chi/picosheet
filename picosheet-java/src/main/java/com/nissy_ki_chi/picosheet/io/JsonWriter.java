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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Group;
import com.nissy_ki_chi.picosheet.Reference;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.TableCell;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.internal.DateTimes;

/**
 * ブックの計算結果を、シートごとに入れ子にした JSON の文字列にします(DESIGN.md 5.9)。
 * <pre>
 * {"main":{"price":1200,"items@":{"price":1200,"total":3600},"rates#":[[0.08,"食品"],[0.10,"その他"]]}}
 * </pre>
 * 数値・文字列・論理値・空は、JSON の数値・文字列・真偽値・null にします。
 * 日時は <code>{"datetime":"2026-12-13T00:00:00.000"}</code>、
 * エラーは <code>{"error":種類,"origin":元のセル,"message":理由,"position":元のセルの式の中の位置}</code> にします。<br>
 * 数値は指数表記にせず、すべての桁を書きます。空白と改行は入れません。<br>
 * 再計算を止めている間(<code>recalcDisable()</code>)は、計算し直す前の値を書きます。
 */
public class JsonWriter {

	/**
	 * オブジェクトを作成します。
	 */
	public JsonWriter() {
	}

	/**
	 * ブックのすべてのシートを、名前の順に JSON にします。
	 * @param book 書き出すブック
	 * @return JSON の文字列
	 */
	public String write(Book book) {
		return write(book, sorted(book.getSheets(), Sheet::getName).stream().map(Sheet::getName).toList());
	}

	/**
	 * 名前で指定したものだけを JSON にします。<br>
	 * シート(<code>result</code>)か、シート名を付けたセル(<code>main!price</code>)・グループ(<code>main!items@</code>)・
	 * テーブル(<code>main!rates#</code>)・テーブルの中のセル(<code>main!rates#R2C1</code>)を指定できます。
	 * <code>!</code> のない名前は、いつもシートの名前です。シートを指定すると、その中のすべてを書きます。<br>
	 * 指定した順に書きます。シートの中はセル、グループ、テーブルの順で、それぞれ名前の順です。同じ名前は1回だけ書きます。
	 * @param book 書き出すブック
	 * @param names 書き出すものの名前
	 * @return JSON の文字列
	 * @throws ReferenceNotFoundException ない名前がある場合。説明には、ない名前をすべて含みます
	 */
	public String write(Book book, Collection<String> names) {
		// シートの名前 → その中の名前 → JSON
		Map<String, Map<String, String>> sheets = new LinkedHashMap<>();
		List<String> problems = new ArrayList<>();
		for (String name : names) {
			if (!add(book, name, sheets)) {
				problems.add("No such sheet, cell, group or table: " + name);
			}
		}
		if (!problems.isEmpty()) {
			throw new ReferenceNotFoundException(String.join("\n", problems));
		}
		Map<String, String> members = new LinkedHashMap<>();
		sheets.forEach((name, contents) -> members.put(name, object(contents)));
		return object(members);
	}

	/**
	 * 名前で指定したセルの値が、どのセルから計算されたかを JSON にします(DESIGN.md 3.26)。<br>
	 * 計算で読んだ参照を元の入力までたどり、見つかったセルを1回ずつ、完全な名前をキーにして書きます。
	 * <pre>
	 * {"main!total":{"formula":"=price*2","value":2400,"references":[
	 *   {"text":"price","position":0,"target":"main!price","found":true,"used":true}]},
	 *  "main!price":{"value":1200}}
	 * </pre>
	 * 式のないセルには、<code>formula</code>と<code>references</code>がありません。
	 * 計算で読まなかった参照(<code>IF</code>で選ばれなかった側など)は、<code>used</code>を<code>false</code>にして書き、その先はたどりません。
	 * グループの参照には、中のセルの名前を<code>cells</code>に書きます。<br>
	 * 並びは、指定したセルから近い順です。
	 * @param book 調べるブック
	 * @param names 調べるものの名前。<code>write(Book, Collection)</code>と同じものを指定できる
	 * @return JSON の文字列
	 * @throws ReferenceNotFoundException ない名前がある場合。説明には、ない名前をすべて含みます
	 */
	public String writeTrace(Book book, Collection<String> names) {
		// 見つけた順に並ぶ。循環していても、同じセルは1回しか調べない
		Set<Cell> found = new LinkedHashSet<>();
		List<String> problems = new ArrayList<>();
		for (String name : names) {
			Collection<Cell> cells = cells(book, name);
			if (cells == null) {
				problems.add("No such sheet, cell, group or table: " + name);
			} else {
				found.addAll(cells);
			}
		}
		if (!problems.isEmpty()) {
			throw new ReferenceNotFoundException(String.join("\n", problems));
		}
		Deque<Cell> queue = new ArrayDeque<>(found);
		Map<String, String> members = new LinkedHashMap<>();
		while (!queue.isEmpty()) {
			Cell cell = queue.poll();
			List<Reference> references = cell.getReferences();
			members.put(cell.getFullyQualifiedName(), trace(cell, references));
			for (Reference reference : references) {
				if (reference.used()) {
					for (Cell referred : reference.cells()) {
						if (found.add(referred)) {
							queue.add(referred);
						}
					}
				}
			}
		}
		return object(members);
	}

	/**
	 * 名前が指すもののセルを、名前の順(テーブルは行ごとの順)に返します。
	 * @return 名前が指すものがなければ null
	 */
	private static Collection<Cell> cells(Book book, String name) {
		if (name == null) {
			return null;
		}
		int separator = name.indexOf('!');
		String sheetName = separator < 0 ? name : name.substring(0, separator);
		if (!book.sheetExists(sheetName)) {
			return null;
		}
		Sheet sheet = book.getSheet(sheetName);
		if (separator < 0) {
			return sheet.getCells();
		}
		String shortName = name.substring(separator + 1);
		if (shortName.contains("!")) {
			return null;
		} else if (sheet.groupExists(shortName)) {
			return sorted(sheet.getGroup(shortName).getCells(), Cell::getName);
		} else if (sheet.tableExists(shortName)) {
			return sheet.getTable(shortName).getCells();
		}
		return sheet.cellExists(shortName) ? List.of(sheet.getCell(shortName)) : null;
	}

	private static String trace(Cell cell, List<Reference> references) {
		Map<String, String> members = new LinkedHashMap<>();
		boolean hasFormula = cell.getCellType() == Cell.CellType.FORMULA;
		if (hasFormula) {
			members.put("formula", string(cell.getFormula()));
		}
		members.put("value", value(cell));
		if (hasFormula) {
			members.put("references", "[" + String.join(",", references.stream().map(JsonWriter::reference).toList()) + "]");
		}
		return object(members);
	}

	private static String reference(Reference reference) {
		Map<String, String> members = new LinkedHashMap<>();
		members.put("text", string(reference.text()));
		members.put("position", Integer.toString(reference.position()));
		members.put("target", reference.target() == null ? "null" : string(reference.target()));
		members.put("found", Boolean.toString(reference.found()));
		members.put("used", Boolean.toString(reference.used()));
		// 範囲の中のセルは名前から分かるが、グループの中のセルは分からない
		if (reference.kind() == Reference.Kind.GROUP) {
			members.put("cells", "[" + String.join(",", sorted(reference.cells(), Cell::getFullyQualifiedName).stream()
					.map(cell -> string(cell.getFullyQualifiedName())).toList()) + "]");
		}
		return object(members);
	}

	/**
	 * 名前が指すものを足します。
	 * @return 名前が指すものがなければ false
	 */
	private static boolean add(Book book, String name, Map<String, Map<String, String>> sheets) {
		if (name == null) {
			return false;
		}
		int separator = name.indexOf('!');
		String sheetName = separator < 0 ? name : name.substring(0, separator);
		if (!book.sheetExists(sheetName)) {
			return false;
		}
		Sheet sheet = book.getSheet(sheetName);
		Map<String, String> contents = new LinkedHashMap<>();
		if (separator < 0) {
			plainCells(sheet).forEach(cell -> contents.put(cell.getName(), value(cell)));
			sorted(sheet.getGroups(), Group::getName).forEach(group -> contents.put(group.getName(), group(group)));
			sorted(sheet.getTables(), Table::getName).forEach(table -> contents.put(table.getName(), table(table)));
		} else {
			String shortName = name.substring(separator + 1);
			if (shortName.contains("!")) {
				return false;
			} else if (sheet.groupExists(shortName)) {
				Group group = sheet.getGroup(shortName);
				contents.put(group.getName(), group(group));
			} else if (sheet.tableExists(shortName)) {
				Table table = sheet.getTable(shortName);
				contents.put(table.getName(), table(table));
			} else {
				try {
					Cell cell = sheet.getCell(shortName);
					contents.put(cell.getName(), value(cell));
				} catch (ReferenceNotFoundException | IllegalArgumentException e) {
					// テーブルの行番号・列番号が大きすぎて int で読めないときは IllegalArgumentException になる
					return false;
				}
			}
		}
		sheets.computeIfAbsent(sheetName, key -> new LinkedHashMap<>()).putAll(contents);
		return true;
	}

	/**
	 * テーブルの中を除いた、シートのセルを名前の順に返します。テーブルの中のセルは、テーブルとして書きます。
	 */
	private static List<Cell> plainCells(Sheet sheet) {
		return sheet.getCells().stream().filter(cell -> !(cell instanceof TableCell)).toList();
	}

	/**
	 * 実行するたびに並びが変わらないように、名前の順に並べます。
	 */
	private static <T> List<T> sorted(Collection<T> items, Function<T, String> name) {
		return items.stream().sorted(Comparator.comparing(name)).toList();
	}

	private static String group(Group group) {
		Map<String, String> members = new LinkedHashMap<>();
		sorted(group.getCells(), Cell::getName).forEach(cell -> members.put(cell.getName(), value(cell)));
		return object(members);
	}

	private static String table(Table table) {
		List<String> rows = new ArrayList<>();
		for (int row = 1; row <= table.getRowSize(); row++) {
			List<String> columns = new ArrayList<>();
			for (int column = 1; column <= table.getColSize(); column++) {
				columns.add(value(table.getCell(row, column)));
			}
			rows.add("[" + String.join(",", columns) + "]");
		}
		return "[" + String.join(",", rows) + "]";
	}

	private static String value(Cell cell) {
		return switch (cell.getValue()) {
			case Value.Empty empty -> "null";
			case Value.Numeric numeric -> numeric.value().toPlainString();
			case Value.Text text -> string(text.value());
			case Value.Bool bool -> bool.value().toString();
			// 文字列にすると文字列の値と区別できないので、オブジェクトにする
			case Value.DateTime dateTime -> object(Map.of("datetime", string(DateTimes.format(dateTime.value()))));
			case Value.Error error -> error(error);
		};
	}

	private static String error(Value.Error error) {
		Map<String, String> members = new LinkedHashMap<>();
		members.put("error", string(error.kind().name()));
		members.put("origin", error.origin() == null ? "null" : string(error.origin()));
		members.put("message", string(error.message()));
		members.put("position", error.position() < 0 ? "null" : Integer.toString(error.position()));
		return object(members);
	}

	/**
	 * オブジェクトを書きます。
	 * @param members 名前と、JSON にした値
	 */
	private static String object(Map<String, String> members) {
		List<String> parts = new ArrayList<>();
		members.forEach((name, json) -> parts.add(string(name) + ":" + json));
		return "{" + String.join(",", parts) + "}";
	}

	private static String string(String text) {
		StringBuilder sb = new StringBuilder(text.length() + 2).append('"');
		text.codePoints().forEach(c -> {
			switch (c) {
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\n' -> sb.append("\\n");
				case '\r' -> sb.append("\\r");
				case '\t' -> sb.append("\\t");
				default -> {
					// 組になっていないサロゲートは UTF-8 で書けないので、制御文字と同じ形にする
					if (c < 0x20 || (0xD800 <= c && c <= 0xDFFF)) {
						sb.append(String.format("\\u%04x", c));
					} else {
						sb.appendCodePoint(c);
					}
				}
			}
		});
		return sb.append('"').toString();
	}

}
