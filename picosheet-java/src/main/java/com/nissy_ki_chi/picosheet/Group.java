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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.internal.NamePatterns;


/**
 * セルの集合を表すオブジェクトです。<br>
 * グループの中には同じシートに属する任意の数のセルを含めることができますが、グループ内のセルの順序は保障されません。
 * @author yusuke nishikawa
 *
 */
public class Group implements CellGroupReference {


	/**
	 * グループ名
	 */
	private String _name;
	/**
	 * ラベル
	 */
	private String _label = "";

	/**
	 * このグループに含まれるセル。<br>
	 * セルの名前は変わることがあるので、名前ではなくセルそのもので持つ。グループに順序の意味はないが、
	 * 計算の結果(どのセルのエラーが伝わるか)や出力が実行のたびに変わらないように、追加した順を保つものにする
	 */
	private final Set<Cell> _cells = new LinkedHashSet<Cell>();

// Groups in Group はしばらく実装中止
//	/**
//	 * このグループに属するグループ
//	 */
//	private Map<STRING, Group> _groups;

	/**
	 * このグループを持っているSheetオブジェクトへの参照
	 */
	private Sheet _sheet;

	/**
	 * グループ名のパターン文字列
	 */
	static final String GROUP_NAME_PATTERN = NamePatterns.GROUP_NAME;

	/**
	 * グループ名の正規表現パターン
	 */
	private static Pattern _groupNamePattern = Pattern.compile(GROUP_NAME_PATTERN);

	/**
	 * 完全修飾グループ名のパターン文字列
	 */
	static final String FULLY_QUALIFIED_GROUP_NAME_PATTERN = Sheet.SHEET_NAME_PATTERN + "!" + GROUP_NAME_PATTERN;

	/**
	 * 完全修飾グループ名の正規表現パターン
	 */
	private static Pattern _fullyQualifiedGroupNamePattern = Pattern.compile(FULLY_QUALIFIED_GROUP_NAME_PATTERN);

	Group(String groupName, Sheet sheet) {

		validateGroupName(groupName);

		_name = groupName;
		_sheet = sheet;
// Groups in Group はしばらく実装中止
//		_groups = new HashMap<STRING, Group>();
	}

	/**
	 * このグループの名前を返します
	 * @return グループの名前
	 */
	public String getName() {
		return _name;
	}

	/**
	 * このグループのラベルを返します。
	 * @return ラベル。付けていなければ空の文字列
	 */
	public String getLabel() {
		return _label;
	}

	/**
	 * このグループにラベルを付けます。ラベルは説明のための文字列で、計算には使いません。
	 * @param label ラベル
	 * @return このオブジェクトへの参照
	 */
	public Group setLabel(String label) {
		this._label = Objects.requireNonNull(label, "Label cannot be null");
		return this;
	}

	/**
	 * このグループの完全修飾名を返します
	 * @return グループの完全修飾名
	 */
	public String getFullyQualifiedName() {
		return _sheet.getName() + "!" + _name;
	}

	/**
	 * グループにセルを追加します。
	 * @param cell 追加するセルオブジェクト
	 * @return このグループ
	 * @throws IllegalArgumentException 別のシートのセルや、シートから削除されたセルを指定した場合
	 */
	public Group addCell(Cell cell) {
		// 追加しようとするセルを持つシートが、このグループを持つシートと同じでなければならない
		if (this._sheet != cell.getSheet()) {
			// 異なる場合、エラー
			throw new IllegalArgumentException("グループ" + this.getName() + "に異なるシート" +
					cell.getSheet() + "に属するセル" + cell.getName() + "を追加しようとしました");
		}
		// 削除されたセルは追加できない
		if (!_sheet.holds(cell)) {
			throw new IllegalArgumentException("シートから削除されたセルは、グループ" + this.getName() + "に追加できません");
		}
		_cells.add(cell);
		// このグループを参照しているセルがある場合、それらのセルが追加したセルを参照していることを登録し、再計算する
		Resolver resolver = _sheet.getBook().getResolver();
		Set<Cell> referencingCells = resolver.getReferencingCells(this);
		for (Cell referencingCell: referencingCells) {
			resolver.registReferences(referencingCell, cell.getFullyQualifiedName());
		}
		_sheet.getBook().getCalculator().recalcReferencingCells(referencingCells);
		return this;
	}

	/**
	 * グループにセルを追加します。
	 * @param cells 追加するセルオブジェクトを格納したCollection
	 * @return このグループ
	 */
	public Group addCells(Collection<Cell> cells) {

		Iterator<Cell> iter = cells.iterator();
		while(iter.hasNext()) {
			addCell(iter.next());
		}
		return this;
	}

	/**
	 * セル名を指定してグループにセルを追加します。<br>
	 * セルは、このグループのあるシートから探します。
	 * @param cellName 追加するセル名。このシートの名前を付けた「シート名!セル名」の形でもよい
	 * @throws ReferenceNotFoundException セル名が見つからなかった場合
	 * @throws IllegalArgumentException 別のシートの名前を付けた場合
	 */
	public Group addCell(String cellName) throws ReferenceNotFoundException {
		addCell(_sheet.getCell(cellName));
		return this;
	}

	/**
	 * セル名を指定してグループにセルを追加します。
	 * @param cellNames 追加するセル名
	 * @return このグループ
	 * @throws ReferenceNotFoundException セル名が見つからなかった場合
	 */
	public Group addCells(String[] cellNames) throws ReferenceNotFoundException {
		for (String cellName: cellNames) {
			addCell(cellName);
		}
		return this;
	}


	/**
	 * グループからセルを削除します。セルはシートに残ります。<br>
	 * 指定したセルがグループに存在しない場合は何もしません
	 * @param cell 削除するセル
	 * @return このグループ
	 */
	public Group deleteCell(Cell cell) {
		deleteCells(List.of(cell));
		return this;
	}

	/**
	 * グループからセルを削除します。セルはシートに残ります。<br>
	 * 指定したセルがグループに存在しない場合は何もしません
	 * @param cellName 削除するセル名
	 * @return このグループ
	 */
	public Group deleteCell(String cellName) {
		return deleteCells(new String[] { cellName });
	}

	/**
	 * グループからセルを削除します。セルはシートに残ります。<br>
	 * 指定したセルがグループに存在しない場合は何もしません
	 * @param cellNames 削除するセル名の配列
	 * @return このグループ
	 */
	public Group deleteCells(String[] cellNames) {
		List<Cell> cells = new ArrayList<Cell>();
		for (String cellName: cellNames) {
			try {
				cells.add(_sheet.getCell(cellName));
			} catch (ReferenceNotFoundException e) {
				// 指定したセル名がシートに存在しない場合、何もしない
			}
		}
		deleteCells(cells);
		return this;
	}

	/**
	 * グループからセルを削除し、グループを参照しているセルを再計算します。
	 */
	void deleteCells(Collection<Cell> cells) {
		if (removeMembers(cells)) {
			membersChanged();
		}
	}

	/**
	 * グループからセルを取り除くだけで、参照の登録と再計算はしません。
	 * @return 1つでも取り除いた場合true
	 */
	boolean removeMembers(Collection<Cell> cells) {
		boolean removed = false;
		for (Cell cell : cells) {
			removed |= _cells.remove(cell);
		}
		return removed;
	}

	/**
	 * グループの中のセルが減ったときや名前が変わったときに、グループを参照しているセルの参照を登録し直し、再計算します。
	 */
	void membersChanged() {
		Set<Cell> referencingCells = _sheet.getBook().getResolver().getReferencingCells(this);
		for (Cell cell : referencingCells) {
			cell.renewReferences();
		}
		_sheet.getBook().getCalculator().recalcReferencingCells(referencingCells);
	}

	/**
	 * 指定したセルがグループに含まれるかを返します。
	 */
	boolean contains(Cell cell) {
		return _cells.contains(cell);
	}

	/**
	 * このグループのセルを返します。並びは追加した順です。<br>
	 * 返すのは変更できないビューです。セルの追加と削除は、{@link #addCell(Cell)} や {@link #deleteCell(Cell)} で行ってください。
	 * グループのセルを足したり消したりすると、ビューの中身も変わります。
	 * 順に見ながら削除するときは、先に {@code List.copyOf(group.getCells())} で写しを作ってください。
	 * @return このグループのセル(変更できない)
	 */
	public Collection<Cell> getCells(){
		// そのまま返すと、参照の登録と再計算をせずに中身を変えられてしまう
		return Collections.unmodifiableSet(_cells);
		// Groups in Group はしばらく実装中止
		//return getCellsImpl(new HashMap<STRING, Cell>(), new HashSet<STRING>());
	}

	/**
	 * 渡された文字列がグループ名として正しいかチェックします。<br>
	 * 正しくない場合、例外がスローされます。
	 * @param groupName チェックするグループ名
	 * @throws IllegalArgumentException グループ名として正しくない場合
	 */
	private void validateGroupName(String groupName) throws IllegalArgumentException {

		if (! _groupNamePattern.matcher(groupName).matches()) {
			throw new IllegalArgumentException("invalid group name \"" + groupName + "\"");
		}
	}


	/**
	 * 渡された文字列がグループ名として正しいかチェックします。<br>
	 * 正しくない場合、例外がスローされます。
	 * @param groupName チェックするグループ名
	 * @return グループ名として正しい場合true、そうでない場合false
	 */
	static boolean isValidGroupName(String groupName) {

		return _groupNamePattern.matcher(groupName).matches();

	}

	/**
	 * 渡された文字列が完全修飾グループ名として正しいかチェックします。<br>
	 * 正しくない場合、例外がスローされます。
	 * @param cellName チェックするグループ名
	 * @return グループ名として正しい場合true、そうでない場合false
	 */
	static boolean isValidFullyQualifiedGroupName(String fullyQualifiedGroupName) {

		return _fullyQualifiedGroupNamePattern.matcher(fullyQualifiedGroupName).matches();

	}

}
