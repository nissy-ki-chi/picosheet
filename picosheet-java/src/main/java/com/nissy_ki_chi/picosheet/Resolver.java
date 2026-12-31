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

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import com.nissy_ki_chi.picosheet.internal.RelativeAddress;


/**
 * セル同士の参照関係を保持するオブジェクトです。
 * @author yusuke nishikawa
 */
class Resolver {


	/**
	 * このオブジェクトを持っているブックへの参照
	 */
	private Book _book;
	/**
	 * このブックのカレントシート参照
	 */
	private Sheet _currentSheet;

	/**
	 * あるセルまたはグループを参照しているほかのセルの集合を保持するMap。<br>
	 * 計算の順番と循環参照の説明が実行のたびに変わらないように、集合は追加した順を保つものにする
	 */
	private Map<String, Set<Cell>> _references;

	/**
	 * 参照しているセルから、_references に登録した名前を引くMap。<br>
	 * 参照先の名前が変わったあとでも、登録をもれなく取り消すために使う
	 */
	private Map<Cell, Set<String>> _registeredNames;


	@SuppressWarnings("unused")
	private Resolver() {
	}

	/**
	 * Bookオブジェクトを指定してこのオブジェクトを作成します
	 * @param book Bookオブジェクト
	 */
	Resolver(Book book) {
		_book = book;
		_references = new HashMap<String, Set<Cell>>();
		_registeredNames = new HashMap<Cell, Set<String>>();
	}

	/**
	 * このブックで既定で使用するシートオブジェクトを指定します
	 * @param currentSheet 選択するシートオブジェクト
	 */
	public void setCurrentSheet(Sheet currentSheet) {
		this._currentSheet = currentSheet;
	}

	/**
	 * このブックで現在選択されているシートオブジェクトを返します
	 * @return 選択されているシートオブジェクト
	 */
	public Sheet getCurrentSheet() {
		return this._currentSheet;
	}

	/**
	 * セル名またはグループ名の完全修飾名を返します
	 * @param sheet 引数nameの属するSheetオブジェクト
	 * @param name セル名またはグループ名
	 * @return セル名またはグループ名の完全修飾名
	 */
	String getFullyQualifiedName(Sheet sheet, String name) {
		if (isFullyQualifiedName(name)) {
			return name;
		} else {
			return sheet.getName() + "!" + name;
		}
	}

	/**
	 * 渡された名前が完全修飾名か否かを返します
	 * @param name セル名
	 * @return セル名が完全修飾名の場合true、そうでない場合false
	 */
	public boolean isFullyQualifiedName(String name) {
		if (name.contains("!")) {
			return true;
		} else {
			return false;
		}
	}

	/**
	 * 完全修飾名からシート名を抽出します。
	 * @param fullyQualifiedName 完全修飾名
	 * @return シート名
	 */
	public String getSheetNameFromFullyQualifiedName(String fullyQualifiedName) {
		if (isFullyQualifiedName(fullyQualifiedName)) {
			return fullyQualifiedName.substring(0, fullyQualifiedName.indexOf("!"));
		} else {
			throw new IllegalArgumentException(fullyQualifiedName + " is not FullyQualifiedName.");
		}
	}

	/**
	 * 指定したセル名のセルが存在するかどうか確認します。<br>
	 * シート名!セル名 の形式で指定した場合で、指定したシートが存在しない場合、ReferenceNotFoundExceptionがスローされます。
	 * @param cellName セル名。シート名!セル名 の形式でも指定できる。シート名を指定しない場合カレントシートから探す。
	 * @return 指定したセルが存在する場合true、そうでない場合false
	 */
	public boolean cellExists(String cellName) {
		// セル名に"!"が含まれている場合、シート名!セル名 の完全修飾名形式である
		if (cellName.contains("!")) {
			String[] sheetCell = cellName.split("!");
			return this._book.getSheet(sheetCell[0]).cellExists(cellName);
		}
		// そうでない場合、セル名 の形式である
		return this._currentSheet.cellExists(cellName);
	}

	/**
	 * セル名の文字列表現からセルオブジェクトを返します。<br>
	 * 指定されたセルが見つからなかった場合、ReferenceNotFoundExceptionがスローされます
	 * @param cellName セル名
	 * @return セルオブジェクト
	 */
	public Cell getCell(String cellName) {
		return getCell(cellName, null);
	}
	
	/**
	 * セル名の文字列表現からセルオブジェクトを返します。<br>
	 * cellNameがテーブルのセルアドレス形式であり、defaultTableが渡されている場合そのテーブルからセルオブジェクトを返します。<br>
	 * 指定されたセルが見つからなかった場合、ReferenceNotFoundExceptionがスローされます
	 * @param cellName セル名
	 * @return セルオブジェクト
	 */
	public Cell getCell(String cellName, Table defaultTable) {
		// セル名に"!"が含まれている場合、シート名!セル名 の形式である
		if (cellName.contains("!")) {
			String[] sheetCell = cellName.split("!");
			return this._book.getSheet(sheetCell[0]).getCell(sheetCell[1]);
		}
		
		// defaultTableが渡されていてcellNameがセルアドレス形式の場合、このテーブルからセルを得る
		if (defaultTable != null && Table.isValidAddressName(cellName)) {
			return defaultTable.getCell(cellName);
		} else {
			// そうでない場合、セル名 の形式である
			return this._currentSheet.getCell(cellName);
		}
	}

	/**
	 * グループ名の文字列表現からセルオブジェクトのコレクションを返します。<br>
	 * 指定されたグループが見つからなかった場合、ReferenceNotFoundExceptionがスローされます
	 * @param groupName グループ名
	 * @return セルオブジェクトを含むコレクション
	 */
	public Collection<Cell> getCellsFromGroup(String groupName) {
		// 対象とするシートの決定
		Sheet targetSheet;
		String targetGroup;
		if (groupName.contains("!")) {
			String[] sheetGroup = groupName.split("!");
			targetSheet = this._book.getSheet(sheetGroup[0]);
			targetGroup = sheetGroup[1];
		} else {
			targetSheet = this._currentSheet;
			targetGroup = groupName;
		}
		// シートに含まれるグループからCellを得る
		return targetSheet.getGroup(targetGroup).getCells();
	}

	/**
	 * テーブル名もしくはテーブル名＋範囲名の文字列表現からセルオブジェクトのコレクションを返します。
	 * テーブル名が見つからなかった場合、ReferenceNotFoundExceptionがスローされます
	 * @param tableName テーブル名
	 * @return セルオブジェクトを含むコレクション
	 */
	public Collection<Cell> getCellsFromTable(String tableName) {
		// 対象とするシートの決定
		Sheet targetSheet;
		String targetTable;
		if (tableName.contains("!")) {
			String[] sheetTable = tableName.split("!");
			targetSheet = this._book.getSheet(sheetTable[0]);
			targetTable = sheetTable[1];
		} else {
			targetSheet = this._currentSheet;
			targetTable = tableName;
		}
		// シートに含まれるテーブルからCellを得る
		int p = targetTable.indexOf('#');
		if ((p > 0) && (p != targetTable.length() - 1)) {
			// テーブル名に範囲指定が付いている場合、その範囲のRangeオブジェクトからコレクションを得る
			Range range = targetSheet.getTable(targetTable.substring(0, p + 1)).getRange(targetTable.substring(p + 1));
			return range.getCells();
		} else {
			// そうでない場合、テーブル全体のコレクションを得る
			return targetSheet.getTable(targetTable).getCells();
		}
	}

	/**
	 * テーブル名もしくはテーブル名＋範囲名の文字列表現から、その範囲のRangeオブジェクトを返します。
	 * テーブル名が見つからなかった場合、ReferenceNotFoundExceptionがスローされます
	 * @param tableName テーブル名
	 * @return テーブル全体、または指定された範囲のRangeオブジェクト
	 * @throws IllegalArgumentException 範囲の指定が正しくない場合
	 */
	Range getRangeFromTable(String tableName) {
		// 対象とするシートの決定
		Sheet targetSheet;
		String targetTable;
		if (tableName.contains("!")) {
			String[] sheetTable = tableName.split("!");
			targetSheet = this._book.getSheet(sheetTable[0]);
			targetTable = sheetTable[1];
		} else {
			targetSheet = this._currentSheet;
			targetTable = tableName;
		}
		int p = targetTable.indexOf('#');
		if ((p > 0) && (p != targetTable.length() - 1)) {
			// テーブル名に範囲指定が付いている場合、その範囲のRangeオブジェクトを返す
			return targetSheet.getTable(targetTable.substring(0, p + 1)).getRange(targetTable.substring(p + 1));
		} else {
			// そうでない場合、テーブル全体のRangeオブジェクトを返す
			return targetSheet.getTable(targetTable).getRange();
		}
	}

	/**
	 * 式の中に書かれた参照の、行の相対参照(RC3、R[-1]C3 など)を行番号に直します(DESIGN.md 3.25)。<br>
	 * テーブルの名前のない範囲(R1C1:RC1)には、式のあるテーブルの名前も付けます。ほかの参照は、渡されたものを返します。
	 * @param cell 式を持つセル
	 * @param name 式の中に書かれた参照
	 */
	static String getAbsoluteName(Cell cell, String name) {
		if (!(cell instanceof TableCell tableCell)) {
			return name;
		}
		String absolute = RelativeAddress.toAbsolute(name, tableCell.getRowNumber());
		boolean bareRange = absolute.indexOf('#') < 0 && absolute.indexOf(':') >= 0;
		return bareRange ? tableCell.getTable().getFullyQualifiedName() + absolute : absolute;
	}

	/**
	 * 式の中に書かれた名前が指すセルの、完全修飾名を返します。<br>
	 * テーブルの中のセルの式では、セルのアドレス(R1C1 など)はそのテーブルのセルを指します。
	 * @param referenceCell 式を持つセル
	 * @param name 式の中に書かれた名前
	 */
	String getReferenceName(Cell referenceCell, String name) {
		name = getAbsoluteName(referenceCell, name);
		if (referenceCell instanceof TableCell tableCell && Table.isValidAddressName(name)) {
			return tableCell.getTable().getFullyQualifiedName() + name;
		}
		return getFullyQualifiedName(referenceCell.getSheet(), name);
	}

	/**
	 * このセルが他のセルを参照していることを登録します
	 * @param referenceCell 他のセルを参照しているセルオブジェクト
	 * @param referencesCellName 参照先のセル名
	 */
	void registReferences(Cell referenceCell, String referencesCellName) {

		String fqn = getReferenceName(referenceCell, referencesCellName);
		_references.computeIfAbsent(fqn, name -> new LinkedHashSet<Cell>()).add(referenceCell);
		_registeredNames.computeIfAbsent(referenceCell, cell -> new HashSet<String>()).add(fqn);
	}

	/**
	 * このセルの、他のセル・グループ・テーブルへの参照の登録を、すべて取り消します
	 * @param referenceCell 参照していたセルオブジェクト
	 */
	void removeReferences(Cell referenceCell) {
		Set<String> names = _registeredNames.remove(referenceCell);
		if (names == null) {
			return;
		}
		for (String name : names) {
			Set<Cell> cells = _references.get(name);
			cells.remove(referenceCell);
			// 参照しているセルが1つも無くなった場合、_referencesから削除する
			if (cells.isEmpty()) {
				_references.remove(name);
			}
		}
	}

	/**
	 * 渡されたセルを参照しているセルを、参照の表をたどってすべて返します。<br>
	 * 長くつながったセルでも深くならないよう、再帰を使わずに幅優先探索でたどります。
	 * @param referenceCell 調査対象のセル
	 * @return 調査対象のセルを直接・間接に参照しているセル
	 */
	Set<Cell> getReferencingCells(Cell referenceCell) {
		Set<Cell> referencingCells = new LinkedHashSet<Cell>();
		Deque<Cell> queue = new ArrayDeque<Cell>();
		queue.add(referenceCell);
		while (!queue.isEmpty()) {
			for (Cell refCell : getDirectReferencingCells(queue.poll())) {
				if (referencingCells.add(refCell)) {
					queue.add(refCell);
				}
			}
		}
		return referencingCells;
	}

	/**
	 * 渡されたセルを直接参照しているセルを返します。<br>
	 * グループやテーブルを通して参照しているセルも含みます。参照しているセルが無い場合、空のSetが返されます。
	 * @param referenceCell 調査対象のセル
	 * @return 調査対象のセルを直接参照しているセル(変更できない)
	 */
	Set<Cell> getDirectReferencingCells(Cell referenceCell) {
		Set<Cell> set = _references.get(referenceCell.getFullyQualifiedName());
		return set == null ? Collections.emptySet() : Collections.unmodifiableSet(set);
	}

	/**
	 * 指定したシートの中のセル・グループ・テーブルを、直接参照しているセルを返します。<br>
	 * そのシートの中の式と、ないものを参照している式も含みます。
	 * @param sheetName シート名。ないシートでもよい
	 * @return 参照しているセル(新しい集合)
	 */
	Set<Cell> getCellsReferencingSheet(String sheetName) {
		String prefix = sheetName + "!";
		Set<Cell> referencingCells = new LinkedHashSet<Cell>();
		for (Map.Entry<String, Set<Cell>> entry : _references.entrySet()) {
			if (entry.getKey().startsWith(prefix)) {
				referencingCells.addAll(entry.getValue());
			}
		}
		return referencingCells;
	}

	/**
	 * 渡されたグループを参照しているセルを返します。<br>
	 * そのグループを参照しているセルが1つも無い場合、空のSetが返されます。
	 * @param referenceGroup 調査対象のグループ
	 * @return 調査対象のグループを参照しているセル
	 */
	Set<Cell> getReferencingCells(Group referenceGroup) {

		Set<Cell> returnCell = new LinkedHashSet<Cell>();
		String groupFqn = referenceGroup.getFullyQualifiedName();
		if (_references.containsKey(groupFqn)) {
			returnCell.addAll(_references.get(groupFqn));
			return returnCell;
		} else {
			return returnCell;
		}
	}

	/**
	 * 指定したグループ名のグループが存在するかどうか確認します。
	 * シート名!グループ名 の形式で指定した場合で、指定したシートが存在しない場合、ReferenceNotFoundExceptionがスローされます
	 * @param groupName グループ名。シート名!グループ名 の形式でも指定できる。シート名を指定しない場合カレントシートから探す。
	 * @return 指定したグループが存在する場合true、そうでない場合false
	 */
	public boolean groupExists(String groupName) {
		// グループ名に"!"が含まれている場合、シート名!グループ名 の形式である
		if (groupName.contains("!")) {
			String[] sheetCell = groupName.split("!");
			return this._book.getSheet(sheetCell[0]).groupExists(groupName);
		}
		// そうでない場合、グループ名 の形式である
		return this._currentSheet.groupExists(groupName);
	}

	/**
	 * グループ名の文字列表現からグループオブジェクトを返します。
	 * グループ名が見つからなかった場合、ReferenceNotFoundExceptionがスローされます
	 * @param groupName グループ名
	 * @return グループブジェクト
	 * @throws ReferenceNotFoundException グループ名が見つからなかった場合
	 */
	public Group getGroup(String groupName) {
		// グループ名に"!"が含まれている場合、シート名!グループ名 の形式である
		if (groupName.contains("!")) {
			String[] sheetGroup = groupName.split("!");
			return this._book.getSheet(sheetGroup[0]).getGroup(sheetGroup[1]);
		}
		// そうでない場合、グループ名 の形式である
		return this._currentSheet.getGroup(groupName);
	}

	/**
	 * このセルがグループを参照していることを登録します
	 * @param cell グループを参照しているセルオブジェクト
	 * @param referenceGroupName 参照先のグループ名
	 */
	void registGroupReferences(Cell cell, String referenceGroupName) {

		String fqn = getFullyQualifiedName(cell.getSheet(), referenceGroupName);
		// _referencesに登録
		registReferences(cell, fqn);
		// グループは存在するか？(別のシートのグループもあるので、シート名からシートを決める)
		Group group = null;
		try {
			group = getGroup(fqn);
		} catch (ReferenceNotFoundException e) {
			// 存在しない場合、それ以上何もしない
			return;
		}

		// 存在する場合、グループのメンバであるセルたちを得る
		// セルたちを引数cellのセルが参照しているセルである、としてすべて_referencesに登録
		for (Cell memberCell: group.getCells()) {
			registReferences(cell, memberCell.getFullyQualifiedName());
		}
	}

	/**
	 * 渡されたテーブルを参照しているセルを返します。<br>
	 * そのテーブルを参照しているセルが1つも無い場合、空のSetが返されます。
	 * @param referenceTable 調査対象のテーブル
	 * @return 調査対象のテーブルを参照しているセル
	 */
	Set<Cell> getReferencingCells(Table referenceTable) {

		Set<Cell> returnCell = new LinkedHashSet<Cell>();
		String tableFql = referenceTable.getFullyQualifiedName();
		if (_references.containsKey(tableFql)) {
			returnCell.addAll(_references.get(tableFql));
			return returnCell;
		} else {
			return returnCell;
		}
	}

	/**
	 * 指定したテーブル名のテーブルが存在するかどうか確認します。<br>
	 * シート名!テーブル名 の形式で指定した場合で、指定したシートが存在しない場合、ReferenceNotFoundExceptionがスローされます
	 * @param tableName テーブル名。シート名!テーブル名 の形式でも指定できる。シート名を指定しない場合カレントシートから探す。
	 * @return 指定したテーブルが存在する場合true、そうでない場合false
	 */
	public boolean tableExists(String tableName) {
		// テーブル名に"!"が含まれている場合、シート名!テーブル名 の形式である
		if (tableName.contains("!")) {
			String[] sheetCell = tableName.split("!");
			return this._book.getSheet(sheetCell[0]).tableExists(tableName);
		}
		// そうでない場合、テーブル名 の形式である
		return this._currentSheet.tableExists(tableName);
	}

	/**
	 * テーブル名の文字列表現からテーブルオブジェクトを返します。<br>
	 * テーブル名が見つからなかった場合、ReferenceNotFoundExceptionがスローされます
	 * @param tableName テーブル名
	 * @return テーブルブジェクト
	 */
	public Table getTable(String tableName)  {
		// テーブル名に"!"が含まれている場合、シート名!テーブル名 の形式である
		if (tableName.contains("!")) {
			String[] sheetTable = tableName.split("!");
			return this._book.getSheet(sheetTable[0]).getTable(sheetTable[1]);
		}
		// そうでない場合、テーブル名 の形式である
		return this._currentSheet.getTable(tableName);
	}

	/**
	 * このセルがテーブルを参照していることを登録します
	 * @param cell テーブルを参照しているセルオブジェクト
	 * @param referenceTableName 参照先のテーブル名
	 */
	void registTableReferences(Cell cell, String referenceTableName) {

		String[] splitFqn  = getFullyQualifiedName(cell.getSheet(), getAbsoluteName(cell, referenceTableName)).split("#");
		String fqn = splitFqn[0] + "#";
		String range = null;
		if (splitFqn.length == 2) {
			range = splitFqn[1];
		}
		// _referencesに登録
		registReferences(cell, fqn);
		// テーブルは存在するか？(別のシートのテーブルもあるので、シート名からシートを決める)
		Table table = null;
		try {
			table = getTable(fqn);
		} catch (ReferenceNotFoundException e) {
			// 存在しない場合、それ以上何もしない
			return;
		}

		// 存在する場合、テーブルのメンバであるセルたちを得る
		// セルたちを引数cellのセルが参照しているセルである、としてすべて_referencesに登録
		Collection<Cell> collection;
		if (range == null) {
			collection = table.getCells();
		} else {
			try {
				collection = table.getRange(range).getCells();
			} catch (IllegalArgumentException e) {
				// 行番号・列番号が0や範囲の外のとき。計算すると参照のエラーになる(TODO #1、DESIGN.md 3.14)
				return;
			}
		}
		for (Cell memberCell: collection) {
			registReferences(cell, memberCell.getFullyQualifiedName());
		}
	}

}
