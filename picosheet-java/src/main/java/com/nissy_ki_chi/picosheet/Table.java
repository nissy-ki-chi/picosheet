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
/**
 *
 */
package com.nissy_ki_chi.picosheet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.internal.FormulaParser;
import com.nissy_ki_chi.picosheet.internal.NamePatterns;
import com.nissy_ki_chi.picosheet.internal.RelativeAddress;
import com.nissy_ki_chi.picosheet.internal.TableShift;

/**
 * セルの行列を表すオブジェクトです。<br>
 * 1つ1つのセルとして、セルの集合として、また行および列方向に順序を持った行列として扱うことができます。<br>
 *
 * テーブル名には末尾に<code>"#"</code>が付きます。テーブルの名前として<code>hoge</code>を使う場合、<code>"hoge#"</code>と指定します。<br>
 * テーブル名だけを指定した場合、それはテーブル全体を指定したことを意味します。たとえば大きさが3*3のテーブル<code>hoge#</code>を
 * 作成した場合、<code>hoge#</code>は9つのセルを含んでいます。<br>
 * テーブル内の特定のセルを指定する場合、"R1C1形式"のセルアドレス指定を行います。インデックスは0から始まるため、
 * <code>hoge#</code>の左上のセルを指定するには<code>hoge#R1C1</code>と指定します。この方法でテーブル内の単一のセルを指定した場合、
 * その扱いは通常のセルと同じです。
 *
 * @author yusuke nishikawa
 *
 */
public class Table implements CellGroupReference {

	/**
	 * テーブル名
	 */
	private String _name;
	/**
	 * ラベル
	 */
	private String _label = "";

	/**
	 * このテーブルを持っているSheetオブジェクトへの参照
	 */
	private Sheet _sheet;
	
	/**
	 * このテーブルのカラム数
	 */
	private int _colSize;

	/**
	 * テーブル名のパターン文字列
	 */
	static final String TABLE_NAME_PATTERN = NamePatterns.TABLE_NAME;

	/**
	 * テーブル名の正規表現パターン
	 */
	private static Pattern _tableNamePattern = Pattern.compile(TABLE_NAME_PATTERN);

	/**
	 * 完全修飾テーブル名のパターン文字列
	 */
	static final String FULLY_QUALIFIED_TABLE_NAME_PATTERN = Sheet.SHEET_NAME_PATTERN + "!" + TABLE_NAME_PATTERN;

	/**
	 * 完全修飾テーブル名の正規表現パターン
	 */
	private static Pattern _fullyQualifiedTableNamePattern = Pattern.compile(FULLY_QUALIFIED_TABLE_NAME_PATTERN);

	/**
	 * アドレスのパターン文字列
	 */
	static final String ADDRESS_PATTERN = NamePatterns.ADDRESS;

	/**
	 * アドレスの正規表現パターン
	 */
	private static Pattern _addressPattern = Pattern.compile(ADDRESS_PATTERN);

	/**
	 * アドレス付きテーブル名のパターン文字列
	 */
	static final String TABLE_NAME_WITH_ADDRESS_PATTERN = TABLE_NAME_PATTERN + ADDRESS_PATTERN;

	/**
	 * アドレス付きテーブル名の正規表現パターン
	 */
	private static Pattern _tableNameWithAddressPattern = Pattern.compile(TABLE_NAME_PATTERN + ADDRESS_PATTERN);

	/**
	 * 完全修飾アドレス付きテーブル名のパターン文字列
	 */
	static final String FULLY_QUALIFIED_TABLE_NAME_WITH_ADDRESS_PATTERN =Sheet.SHEET_NAME_PATTERN + "!" +  TABLE_NAME_PATTERN + ADDRESS_PATTERN;

	/**
	 * 完全修飾アドレス付きテーブル名の正規表現パターン
	 */
	private static Pattern _fullyQualifiedtableNameWithAddressPattern = Pattern.compile(FULLY_QUALIFIED_TABLE_NAME_WITH_ADDRESS_PATTERN);




	/**
	 * 範囲のパターン文字列
	 */
	static final String RANGE_PARSE_PATTERN =
		"^(?:" +
		"(?:(R[0-9]+)(C[0-9]+)(:)(R[0-9]+)(C[0-9]+))|(?:(R[0-9]+)(C[0-9]+)(:)(R[0-9]+)(Cx))|(?:(R[0-9]+)(C[0-9]+)(:)(Rx)(C[0-9]+))|(?:(R[0-9]+)(C[0-9]+)(:)(Rx)(Cx))" + "|" +
		"(?:(R[0-9]+)(Cx))|(?:(Rx)(C[0-9]+))" + "|" +
		")$";

	static final String RANGE_PATTERN_BASE = NamePatterns.RANGE_BASE;

	static final String RANGE_PATTERN =
		"^(?:" +
		RANGE_PATTERN_BASE +
		")$";

	/**
	 * 範囲のパース用の正規表現パターン
	 */
	private static Pattern _RangeParsePattern = Pattern.compile(RANGE_PARSE_PATTERN);

	/**
	 * 範囲の正規表現パターン
	 */
	private static Pattern _RangePattern = Pattern.compile(RANGE_PATTERN);

	/**
	 * 範囲付きテーブル名のパターン文字列
	 */
	static final String TABLE_NAME_WITH_RANGE_PATTERN =
		TABLE_NAME_PATTERN + "(?:" + RANGE_PATTERN_BASE + ")";

	/**
	 * 範囲付きテーブル名の正規表現パターン
	 */
	private static Pattern _tableNameWithRangePattern = Pattern.compile(TABLE_NAME_WITH_RANGE_PATTERN);

	/**
	 * 完全修飾範囲付きテーブル名のパターン文字列
	 */
	static final String FULLY_QUALIFIED_TABLE_NAME_WITH_RANGE_PATTERN =Sheet.SHEET_NAME_PATTERN + "!" +  TABLE_NAME_WITH_RANGE_PATTERN;

	/**
	 * 完全修飾範囲付きテーブル名の正規表現パターン
	 */
	private static Pattern _fullyQualifiedtableNameWithRangePattern = Pattern.compile(FULLY_QUALIFIED_TABLE_NAME_WITH_RANGE_PATTERN);

	/**
	 * テーブルの行。行番号から直接取り出せるように ArrayList で持ち、各行に自分の行番号も持たせる(DESIGN.md 3.20)
	 */
	private final List<Row> _rows = new ArrayList<Row>();


	/**
	 * テーブル名とシートオブジェクト、行数、カラムサイズを指定してオブジェクトを作成します。
	 * @param tableName テーブル名
	 * @param rowSize テーブルの行数
	 * @param colSize テーブルの列数
	 * @param sheet このテーブルを持っているSheetオブジェクトへの参照
	 * @throws IllegalArgumentException
	 */
	Table(String tableName, int rowSize, int colSize, Sheet sheet) throws IllegalArgumentException {

		validateTableName(tableName);

		// rowSizeとcolSizeは1以上でなければならない
		if (rowSize < 1 || colSize < 1) {
			throw new IllegalArgumentException("invalid table size. " +
					" row=" + Integer.toString(rowSize) + " col=" + Integer.toString(colSize));
		}

		sheet.getBook().reserveCells(rowSize, colSize);

		_name = tableName;
		_colSize = colSize;
		_sheet = sheet;
		createRows(0, rowSize);
	}
	
	/**
	 * 渡された文字列がテーブル名として正しいかチェックします。<br>
	 * 正しくない場合、例外がスローされます。
	 * @param tableName チェックするテーブル名
	 * @throws IllegalArgumentException テーブル名として正しくない場合
	 */
	private void validateTableName(String tableName) throws IllegalArgumentException {

		if (!isValidTableName(tableName)) {
			throw new IllegalArgumentException("invalid table name \"" + tableName + "\"");
		}
	}

	/**
	 * 渡された文字列がテーブル名として正しいかチェックします。
	 * @param tableName チェックするテーブル名
	 * @return テーブル名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidTableName(String tableName) {

		return _tableNamePattern.matcher(tableName).matches();

	}

	/**
	 * 渡された文字列が完全修飾テーブル名として正しいかチェックします。
	 * @param cellName チェックするテーブル名
	 * @return テーブル名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidFullyQualifiedTableName(String fullyQualifiedTableName) {

		return _fullyQualifiedTableNamePattern.matcher(fullyQualifiedTableName).matches();

	}
	
	/**
	 * 渡された文字列がアドレス名として正しいかチェックします。
	 * @param addressname チェックするアドレス名
	 * @return アドレス名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidAddressName(String addressname) {
		return _addressPattern.matcher(addressname).matches();
	}

	/** 渡された文字列がアドレス付きテーブル名として正しいかチェックします。<
	 * @param tableNameWithAddress チェックするアドレス付きテーブル名
	 * @return アドレス付きテーブル名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidTableNameWithAddress(String tableNameWithAddress) {

		return _tableNameWithAddressPattern.matcher(tableNameWithAddress).matches();

	}

	/** 渡された文字列が完全修飾アドレス付きテーブル名として正しいかチェックします。
	 * @param tableNameWithAddress チェックするアドレス付きテーブル名
	 * @return アドレス付きテーブル名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidFullyQualifiedTableNameWithAddress(String fullyQualifiedTableNameWithAddress) {

		return _fullyQualifiedtableNameWithAddressPattern.matcher(fullyQualifiedTableNameWithAddress).matches();

	}

	/**
	 * 渡された文字列が範囲名として正しいかチェックします
	 * @param rangeName チェックする範囲名
	 * @return 範囲名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidRangeName(String rangeName) {
		return _RangePattern.matcher(rangeName).matches();
	}

	/**
	 * 渡された文字列が範囲付きテーブル名として正しいかチェックします。
	 * @param tableNameWithRange チェックする範囲付きテーブル名
	 * @return 範囲付きテーブル名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidTableNameWithRange(String tableNameWithRange) {

		return _tableNameWithRangePattern.matcher(tableNameWithRange).matches();

	}

	/**
	 * 渡された文字列が完全修飾範囲付きテーブル名として正しいかチェックします。
	 * @param tableNameWithRange チェックする完全修飾範囲付きテーブル名
	 * @return 完全修飾範囲付きテーブル名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidFullyQualifiedTableNameWithRange(String fullyQualifiedTableNameWithRange) {

		return _fullyQualifiedtableNameWithRangePattern.matcher(fullyQualifiedTableNameWithRange).matches();
	}


	/**
	 * 渡された文字列が範囲名として正しいかチェックします。<br>
	 * 正しくない場合、例外がスローされます。
	 * @param rangeName チェックする範囲名
	 * @throws IllegalArgumentException テーブル名として正しくない場合
	 */
	private void validateRangeName(String rangeName) throws IllegalArgumentException {

		if (!isValidRangeName(rangeName)) {
			throw new IllegalArgumentException("invalid range name \"" + rangeName + "\"");
		}
	}

	/**
	 * このオブジェクトを持つSheetオブジェクトを返します。
	 * @return このオブジェクトを持つSheetオブジェクト
	 */
	Sheet getSheet() {
		return _sheet;
	}
	
	/**
	 * このテーブルの名前を返します
	 * @return テーブルの名前
	 */
	public String getName() {
		return _name;
	}

	/**
	 * このテーブルのラベルを返します。
	 * @return ラベル。付けていなければ空の文字列
	 */
	public String getLabel() {
		return _label;
	}

	/**
	 * このテーブルにラベルを付けます。ラベルは説明のための文字列で、計算には使いません。
	 * @param label ラベル
	 * @return このオブジェクトへの参照
	 */
	public Table setLabel(String label) {
		this._label = Objects.requireNonNull(label, "Label cannot be null");
		return this;
	}

	/**
	 * このテーブルの完全修飾名を返します
	 * @return このテーブルの完全修飾名
	 */
	public String getFullyQualifiedName() {
		return _sheet.getName() + "!" + _name;
	}

	/**
	 * このテーブルの行方向の末尾に新しい行を1行追加します。
	 * @return このテーブル
	 */
	public Table addRow() {
		return addRow(1);
	}

	/**
	 * このテーブルの行方向の末尾に新しい行を指定した行数だけ追加します。<br>
	 * このテーブルを参照しているセルは再計算されます。たくさんの行を足すときは、1行ずつではなくまとめて足すと速くなります。
	 * @param addRowCount 追加する行数
	 * @return このテーブル
	 * @throws IllegalArgumentException 行数の指定が1未満の場合
	 */
	public Table addRow(int addRowCount) {

		// addRowCountが1以下であってはならない
		if (addRowCount < 1) {
			throw new IllegalArgumentException("invalid addRowCount: " + Integer.toString(addRowCount));
		}

		_sheet.getBook().reserveCells(addRowCount, _colSize);
		int oldRowSize = getRowSize();
		createRows(oldRowSize, addRowCount);
		cellsAdded(cellsInRows(oldRowSize, getRowSize()));
		return this;
	}

	/**
	 * 新しい行を作って入れ、後ろの行の番号を付け直します。参照の登録と再計算はしません。
	 * @param index 入れる位置(0から)
	 * @param count 行数
	 */
	private void createRows(int index, int count) {
		List<Row> newRows = new ArrayList<Row>(count);
		for (int i = 0; i < count; i++) {
			newRows.add(new Row(this, index + i + 1, _colSize));
		}
		_rows.addAll(index, newRows);
		for (int i = index + count; i < _rows.size(); i++) {
			_rows.get(i).setRowNumber(i + 1);
		}
	}

	/**
	 * 指定した行のセルを、行ごとの順に返します。
	 * @param from 最初の行(0から)
	 * @param to 最後の行の次(0から)
	 */
	private List<Cell> cellsInRows(int from, int to) {
		List<Cell> cells = new ArrayList<Cell>((to - from) * _colSize);
		for (Row row : _rows.subList(from, to)) {
			cells.addAll(Arrays.asList(row.getCols()));
		}
		return cells;
	}

	/**
	 * セルが増えたときに、このテーブルを参照しているセルを再計算します。<br>
	 * 渡したセルの式と、渡したセルを名前(t#R4C1)で参照しているセルも再計算します。
	 * まだなかったセルを参照していて、エラーになっていたセルも、これで直ります。
	 * @param newCells 新しくできたセル
	 */
	void cellsAdded(Collection<Cell> newCells) {
		Set<Cell> targets = _sheet.getBook().getResolver().getReferencingCells(this);
		targets.addAll(newCells);
		_sheet.getBook().getCalculator().recalcReferencingCells(targets);
	}

	/**
	 * 末尾に行を足します。式の写しと値を続けて入れられるように、再計算はしません(DESIGN.md 5.14)。
	 * セルの数の上限は、呼び出し側で先に確かめてください({@link Book#reserveCells(long, long)})。
	 * @param count 足す行数
	 * @return 再計算の要るセル。新しいセルと、このテーブルを参照しているセル
	 */
	Set<Cell> appendRowsWithoutRecalc(int count) {
		int oldRowSize = getRowSize();
		createRows(oldRowSize, count);
		Set<Cell> targets = _sheet.getBook().getResolver().getReferencingCells(this);
		targets.addAll(cellsInRows(oldRowSize, getRowSize()));
		return targets;
	}

	/**
	 * このテーブルの列方向の末尾に新しい列を1列追加します。
	 * @return このテーブル
	 */
	public Table addColumn() {
		return addColumn(1);
	}

	/**
	 * このテーブルの列方向の末尾に新しい列を指定した列数だけ追加します。
	 * @param addColumnCount 追加する列数
	 * @return このテーブル
	 * @throws IllegalArgumentException 列数の指定が0未満の場合
	 */
	public Table addColumn(int addColumnCount) {

		// addColumnCountが1以下であってはならない
		if (addColumnCount < 1) {
			throw new IllegalArgumentException("ingalid addColumnCount: " + Integer.toString(addColumnCount));
		}
		
		_sheet.getBook().reserveCells(_rows.size(), addColumnCount);
		// すべての行に対し、末尾に列を追加する
		int oldColSize = _colSize;
		_colSize += addColumnCount;
		List<Cell> newCells = new ArrayList<Cell>(_rows.size() * addColumnCount);
		for (Row row : _rows) {
			row.addColumn(addColumnCount);
			for (int i = oldColSize; i < _colSize; i++) {
				newCells.add(row.getCellByIndex(i));
			}
		}
		cellsAdded(newCells);
		return this;
	}
	
	/**このテーブルの指定した位置に、指定した行数の行を挿入します。挿入位置がテーブルの行数より大きい場合、テーブルの末尾に追加されます。<br>
	 * ブックの中の式の参照は、同じセルを指し続けるように書き換えます。3行目に1行挿入すると、<code>t#R3C1</code>は<code>t#R4C1</code>に、
	 * <code>t#R1C1:R5C1</code>は<code>t#R1C1:R6C1</code>になります。
	 * @param rowPos 挿入する位置(1から)
	 * @param insertRowCount 挿入する行数
	 * @return このテーブル
	 * @throws IllegalArgumentException 位置か行数が1未満の場合
	 */
	public Table insertRow(int rowPos, int insertRowCount) {
	
		if (rowPos < 1) throw new IllegalArgumentException("rowPosは1以上でなければなりません。" + rowPos);
		if (insertRowCount < 1) throw new IllegalArgumentException("insertRowCountは1以上でなければなりません。" + insertRowCount);

		if (getRowSize() < rowPos) {
			return addRow(insertRowCount);
		}
		_sheet.getBook().reserveCells(insertRowCount, _colSize);
		TableShift shift = new TableShift(TableShift.Axis.ROW, rowPos, insertRowCount, false, getRowSize());
		changeStructure(shift, List.of(), () -> createRows(rowPos - 1, insertRowCount));
		return this;
	}

	/**
	 * このテーブルの指定した位置に1行挿入します。挿入位置がテーブルの行数より大きい場合、テーブルの末尾に1行追加されます。
	 * @param rowPos 挿入する位置(1から)
	 * @return このテーブル
	 */
	public Table insertRow(int rowPos) {
		return insertRow(rowPos, 1);
	}


	/**このテーブルの指定した位置に1列挿入します。
	 * @param columnPos 挿入する位置(1から)
	 * @return このテーブル
	 * @throws IllegalArgumentException 位置がテーブルの外の場合
	 */
	public Table insertColumn(int columnPos) {

		return insertColumn(columnPos, 1);
	}

	/**このテーブルの指定した位置に、指定した列数の列を挿入します。末尾に足すときは{@link #addColumn(int)}を使います。<br>
	 * ブックの中の式の参照は、同じセルを指し続けるように書き換えます。
	 * @param columnPos 挿入する位置(1から)
	 * @param size 挿入する列数
	 * @return このテーブル
	 * @throws IllegalArgumentException 位置がテーブルの外の場合や、列数が1未満の場合
	 */
	public Table insertColumn(int columnPos, int size) {
		if (columnPos < 1 || _colSize < columnPos) {
			throw new IllegalArgumentException("invalid columnPos: " + Integer.toString(columnPos) + " table columnsize: " + Integer.toString(_colSize));
		}
		if (size < 1) {
			throw new IllegalArgumentException("invalid insertColumnCount: " + Integer.toString(size));
		}

		_sheet.getBook().reserveCells(_rows.size(), size);
		TableShift shift = new TableShift(TableShift.Axis.COLUMN, columnPos, size, false, _colSize);
		changeStructure(shift, List.of(), () -> {
			_colSize += size;
			for (Row row : _rows) {
				row.insertColumn(columnPos, size);
			}
		});
		return this;
	}

	/**
	 * このテーブルの指定した位置の行を1行削除します。
	 * @param rowPos 削除する位置(1から)
	 * @return このテーブル
	 * @throws IllegalArgumentException 位置がテーブルの外の場合や、行が1つも残らなくなる場合
	 * @see #deleteRow(int, int)
	 */
	public Table deleteRow(int rowPos) {
		return deleteRow(rowPos, 1);
	}

	/**
	 * このテーブルの指定した位置から、指定した行数の行を削除します。<br>
	 * ブックの中の式の参照は、同じセルを指し続けるように書き換えます。3行目を削除すると、<code>t#R4C1</code>は<code>t#R3C1</code>に、
	 * <code>t#R1C1:R5C1</code>は<code>t#R1C1:R4C1</code>になります。
	 * 削除したセルへの参照は<code>#REF!</code>に書き換え、式の値は参照のエラーになります。<br>
	 * 削除したセルがグループに入っていれば、グループからも削除します。
	 * @param rowPos 削除する最初の位置(1から)
	 * @param count 削除する行数
	 * @return このテーブル
	 * @throws IllegalArgumentException 削除する行がテーブルの外にある場合や、行が1つも残らなくなる場合。
	 *         テーブルごと消すときは{@link Sheet#deleteTable(Table)}を使う
	 */
	public Table deleteRow(int rowPos, int count) {
		checkDeletion("row", rowPos, count, getRowSize());

		TableShift shift = new TableShift(TableShift.Axis.ROW, rowPos, count, true, getRowSize());
		List<Row> deletedRows = _rows.subList(rowPos - 1, rowPos - 1 + count);
		changeStructure(shift, cellsInRows(rowPos - 1, rowPos - 1 + count), () -> {
			for (Row row : deletedRows) {
				// 後から残ったセルと同じ名前にならないようにする
				row.setRowNumber(-1);
			}
			deletedRows.clear();
			for (int i = rowPos - 1; i < _rows.size(); i++) {
				_rows.get(i).setRowNumber(i + 1);
			}
		});
		return this;
	}

	/**
	 * このテーブルの指定した位置の列を1列削除します。
	 * @param columnPos 削除する位置(1から)
	 * @return このテーブル
	 * @throws IllegalArgumentException 位置がテーブルの外の場合や、列が1つも残らなくなる場合
	 * @see #deleteColumn(int, int)
	 */
	public Table deleteColumn(int columnPos) {
		return deleteColumn(columnPos, 1);
	}

	/**
	 * このテーブルの指定した位置から、指定した列数の列を削除します。<br>
	 * 式の中の参照とグループの扱いは、{@link #deleteRow(int, int)}と同じです。
	 * @param columnPos 削除する最初の位置(1から)
	 * @param count 削除する列数
	 * @return このテーブル
	 * @throws IllegalArgumentException 削除する列がテーブルの外にある場合や、列が1つも残らなくなる場合
	 */
	public Table deleteColumn(int columnPos, int count) {
		checkDeletion("column", columnPos, count, _colSize);

		List<Cell> deletedCells = new ArrayList<Cell>(_rows.size() * count);
		for (Row row : _rows) {
			for (int i = 0; i < count; i++) {
				deletedCells.add(row.getCellByPosition(columnPos + i));
			}
		}
		TableShift shift = new TableShift(TableShift.Axis.COLUMN, columnPos, count, true, _colSize);
		changeStructure(shift, deletedCells, () -> {
			_colSize -= count;
			for (Row row : _rows) {
				row.deleteColumn(columnPos, count);
			}
		});
		return this;
	}

	private static void checkDeletion(String axis, int position, int count, int size) {
		// 足し算にすると、大きな数であふれる
		if (position < 1 || count < 1 || size < position || size - position + 1 < count) {
			throw new IllegalArgumentException("Cannot delete " + count + " " + axis + "(s) at " + position
					+ ": the table has " + size);
		}
		if (count == size) {
			throw new IllegalArgumentException("Cannot delete all " + axis + "s; delete the table instead");
		}
	}

	/**
	 * 行か列の挿入・削除と、それに合わせた参照の書き換えと再計算をします(DESIGN.md 3.21)。
	 * @param shift 番号の動き
	 * @param deletedCells 削除するセル
	 * @param change テーブルの中身を変える処理
	 */
	private void changeStructure(TableShift shift, List<Cell> deletedCells, Runnable change) {
		Book book = _sheet.getBook();
		Set<Cell> deleted = new HashSet<Cell>(deletedCells);
		for (Cell cell : deleted) {
			cell.removeReferenceFromResolver();
		}

		// このテーブルを参照しているセル。グループを通して参照しているものも含む
		Set<Cell> referencingCells = new LinkedHashSet<Cell>();
		for (Group group : _sheet.getGroups()) {
			if (group.getCells().stream().anyMatch(cell -> cell instanceof TableCell member && member.getTable() == this)) {
				referencingCells.addAll(book.getResolver().getReferencingCells(group));
				group.removeMembers(deleted);
			}
		}
		for (Sheet sheet : book.getSheets()) {
			for (Cell cell : sheet.allCells()) {
				if (!deleted.contains(cell) && shiftReferences(cell, shift)) {
					referencingCells.add(cell);
				}
			}
		}

		change.run();

		for (Cell cell : referencingCells) {
			cell.renewReferences();
		}
		// 動いたセルで起きたエラーは、元のセルの名前も変わるので、テーブルの中のセルも計算し直す
		Collection<Cell> cells = getCells();
		for (Cell cell : cells) {
			cell.renewErrorOrigin();
		}
		referencingCells.addAll(cells);
		book.getCalculator().recalcReferencingCells(referencingCells);
	}

	/**
	 * セルの式の中の、このテーブルへの参照を書き換えます。参照のほかの部分は、書かれたとおりに残します。
	 * @return このテーブルへの参照があった場合true
	 */
	private boolean shiftReferences(Cell cell, TableShift shift) {
		boolean[] found = { false };
		int oldRow = cell instanceof TableCell tableCell ? tableCell.getRowNumber() : 0;
		int newRow = isInThisTable(cell) ? shift.movedRow(oldRow) : oldRow;
		cell.rewriteReferences(name -> {
			int addressStart = addressStart(cell, name);
			if (addressStart < 0) {
				// ほかのテーブルへの相対参照も、式のあるセルが動けば、同じセルを指すように差を直す
				int start = name.indexOf('#') + 1;
				return start == 0 ? name : name.substring(0, start) + RelativeAddress.shift(name.substring(start), oldRow, newRow, null);
			}
			found[0] = true;
			String newAddress = RelativeAddress.shift(name.substring(addressStart), oldRow, newRow, shift);
			return newAddress == null ? FormulaParser.BROKEN_REFERENCE : name.substring(0, addressStart) + newAddress;
		});
		return found[0];
	}

	private boolean isInThisTable(Cell cell) {
		return cell instanceof TableCell tableCell && tableCell.getTable() == this;
	}

	/**
	 * 式の中の名前がこのテーブルを指すなら、名前の中で位置や範囲(R1C1など)が始まる場所を返します。指していなければ-1を返します。
	 */
	int addressStart(Cell cell, String name) {
		int sharp = name.indexOf('#');
		if (sharp < 0) {
			// テーブルの中の式では、R1C1 や R1C1:RC1 だけでそのテーブルを指す
			return isInThisTable(cell) && RelativeAddress.isBareAddress(name) ? 0 : -1;
		}
		String tableName = name.substring(0, sharp + 1);
		String fullName = tableName.contains("!") ? tableName : cell.getSheet().getName() + "!" + tableName;
		return fullName.equals(getFullyQualifiedName()) ? sharp + 1 : -1;
	}


	/**
	 * このテーブルの行数を返します
	 * @return このテーブルの行数
	 */
	public int getRowSize() {
		return _rows.size();
	}

	/**
	 * このテーブルの列数を返します
	 * @return このテーブルの列数
	 */
	public int getColSize() {
		return _colSize;
	}

	/**
	 * このテーブル全体を現すRangeオブジェクトを返します。<br>
	 * これは、<code>getRange("R1C1:RxCx")</code>を指定したのと同じです。
	 * @return Rangeオブジェクト
	 */
	public Range getRange() {
		return getRange("R1C1:RxCx");
	}

	/**
	 * このテーブルの指定した範囲を表すRangeオブジェクトを返します。<br>
	 * テーブルの範囲指定として以下のような指定が可能です。<br>
	 * <table border="1">
	 * <tr>
	 * <th>指定</th><th>説明</th>
	 * </tr>
	 * <tr><td>R1C1:RxCx</td><td>このテーブルすべて</td></tr>
	 * <tr><td>R3Cx</td><td>3行目(行インデックス2)のすべての列</td></tr>
	 * <tr><td>RxC4</td><td>4列目(列インデックス3)のすべての行</td></tr>
	 * <tr><td>R3C1:R6Cx</td><td>3行目から6行目のすべての列</td></tr>
	 * <tr><td>R1C3:RxC6</td><td>3列目から6列目のすべての行</td></tr>
	 * <tr><td>R1C1:R1C1</td><td>1行1列から1行1列の1x1の範囲、つまりtableの左上のセル</td></tr>
	 * <tr><td>R4C3:R6C5</td><td>4行3列から6行4列の3x3の範囲</td></tr>
	 * <tr><td>R4C3:R6Cx</td><td>4行3列から5行最大列まで</td></tr>
	 * <tr><td>R4C3:RxC7</td><td>4行3列から最大行7列まで</td></tr>
	 * <tr><td>R4C3:RxCx</td><td>4行3列から最大行最大列まで</td></tr>
	 * </table>
	 * @param range このテーブルの範囲を表す文字列
	 * @return Rangeオブジェクト
	 * @throws IllegalArgumentException rangeに指定されたテーブル範囲指定文字列が正しくない場合
	 */
	public Range getRange(String range) throws IllegalArgumentException {

		validateRangeName(range);

		String rowFromStr = "";
		String colFromStr = "";
		String rowToStr = "";
		String colToStr = "";

		int rowFrom = 0;
		int colFrom = 0;
		int rowTo = 0;
		int colTo = 0;

		// range からセル範囲を得る
		Matcher matcher = _RangeParsePattern.matcher(range);
		List<String> tokens = new ArrayList<String>();

		while (matcher.find()) {
			for (int i = 1; i <= matcher.groupCount(); i++) {
				if (matcher.group(i) != null) {
					tokens.add(matcher.group(i));
				}
			}
		}

		switch (tokens.size()) {
		case 2:
			// テーブル全体、あるいは一行、あるいは1列
			rowFromStr = tokens.get(0).substring(1);
			colFromStr = tokens.get(1).substring(1);

//			// "RxCx"の場合
//			if (rowFromStr.equals("x") && colFromStr.equals("x")) {
//				rowFrom = _rows.size() - 1;
//				rowTo = rowFrom;
//				colFrom = _colSize - 1;
//				colTo = colFrom;
//				return new Range(this, rowFrom, colFrom, rowTo, colTo);
//			}

			// RnCxあるいはRxCnの場合、1行もしくは1列選択
			if (rowFromStr.equals("x")) {
				rowFrom = 1;
				rowTo = getRowSize();
			} else {
				rowFrom = Integer.parseInt(rowFromStr);
				rowTo = rowFrom;
			}
			if (colFromStr.equals("x")) {
				colFrom = 1;
				colTo = _colSize;
			} else {
				colFrom = Integer.parseInt(colFromStr);
				colTo = colFrom;
			}
			break;
		case 5:
			// それ以外の範囲
			rowFromStr = tokens.get(0).substring(1);
			colFromStr = tokens.get(1).substring(1);
			// 3番目の要素は":"なので無視
			rowToStr = tokens.get(3).substring(1);
			colToStr = tokens.get(4).substring(1);

			// FromとToの指定がある場合、From側には必ず数字が入っている
			rowFrom = Integer.parseInt(rowFromStr);
			colFrom = Integer.parseInt(colFromStr);
			// To側は空の指定の場合がある
			if (rowToStr.equals("x")) {
				rowTo = getRowSize();
			} else {
				rowTo = Integer.parseInt(rowToStr);
			}
			if (colToStr.equals("x")) {
				colTo = _colSize;
			} else {
				colTo = Integer.parseInt(colToStr);
			}
			break;
		default:
			// それ以外の場合、validateRangeName()でチェックできていない。RangePatternの正規表現がおかしい。
			assert false: "unknown range " + range;
		}
		// レンジを作成して返す
		return new Range(this, rowFrom, colFrom, rowTo, colTo);
	}

	/**
	 * このテーブルの指定された位置のCellオブジェクトを返します
	 * @param rowPos 行位置(1から)
	 * @param colPos 列位置(1から)
	 * @return 指定された位置のCellオブジェクト
	 * @throws IllegalArgumentException 位置がテーブルの外の場合
	 */
	public Cell getCell(int rowPos, int colPos) {
		if (rowPos < 1) throw new IllegalArgumentException("rowPosは1以上でなければなりません。" + rowPos);
		if (colPos < 1) throw new IllegalArgumentException("colPosは1以上でなければなりません。" + colPos);
		if (getRowSize() < rowPos) throw new IllegalArgumentException("rowPosが大きすぎます。" + rowPos);
		if (_colSize < colPos) throw new IllegalArgumentException("colPosが大きすぎます。" + colPos);
		
		return _rows.get(rowPos - 1).getCellByPosition(colPos);
	}

	/**
	 * このテーブルの指定された位置のCellオブジェクトを返します
	 * @param cellAddress このテーブルのセルアドレス(R1C1形式)
	 * @return 指定された位置のCellオブジェクト。
	 */
	public Cell getCell(String cellAddress) {
		if (!TableCell.isValidCellName(cellAddress)) {
			throw new IllegalArgumentException("ingalid cellAddress: " + cellAddress);
		}

		String[] address = cellAddress.split("[RrCc]");
		int rowPos = Integer.parseInt(address[1]);
		int colPos = Integer.parseInt(address[2]);
		if (getRowSize() < rowPos) throw new IllegalArgumentException("rowPosが大きすぎます。" + rowPos);
		if (_colSize < colPos) throw new IllegalArgumentException("colPosが大きすぎます。" + colPos);

		if ((colPos <= getColSize()) && (rowPos <= getRowSize())) {
			return getCell(rowPos, colPos);
		}
		return null;
	}

	/* (非 Javadoc)
	 * @see com.nissy_ki_chi.picosheet.CellGroupReference#getCells()
	 */
	public Collection<Cell> getCells() {
		return cellsInRows(0, _rows.size());
	}

}
