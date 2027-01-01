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

import java.math.MathContext;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.Cell.CellStatus;
import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.internal.FormulaParser;
import com.nissy_ki_chi.picosheet.internal.Limits;
import com.nissy_ki_chi.picosheet.internal.NamePatterns;

/**
 * 複数のセル、グループを持つことのできる"シート"です。<br>
 *
 * 初期状態のシートにはセルが1つもありません。シートには絶対アドレスが無く、ちょうど真っ白な紙のような状態となっています。
 * この真っ白なシートに対してセルを1つづつ追加していきます。セルにはセル名を指定し、このセル名がセルアドレスの代わりとなります。
 * 1つのシートの中に同じ名前のセルを複数作ることはできません。<br>
 *
 * シートにはセルに加え、グループとテーブルを加えることができます。<br>
 * グループは複数のセルの集合を表すものです。グループもセルと同様ユニークな名前を
 * 付けますが、グループ名には末尾に"@"を加えます。<br>
 * テーブルはグループと同じくセルの集合ですが、セルが行と列に順序を保った状態で保持されているためデータの保持に便利です。
 * テーブル名には末尾に"#"を加えます。テーブル内のセルにアクセスするにはテーブル名の後ろに"R1C1形式"でテーブル内のセルアドレスを指定します。<br>
 *
 * セル、グループともに任意の数をシートに追加することができます。<br>
 * シートごとに保持する数値の精度を指定することができます。<br>
 *
 * @author yusuke nishikawa
 *
 */
public class Sheet implements Comparable<Sheet> {

	public static final MathContext DEFAULT_MATH_CONTEXT = MathContext.DECIMAL64;

	/**
	 * シート名
	 */
	private String _name;
	/**
	 * ラベル
	 */
	private String _label = "";
	/**
	 * このシートの計算精度
	 */
	private MathContext _mc = DEFAULT_MATH_CONTEXT;

	/**
	 * このシートが持つセルのMap
	 */
	private HashMap<String, Cell> _cells;
	/**
	 * セルから、そのセルの入っているグループを引くMap。グループに入っていないセルは含まない
	 */
	private final Map<Cell, Set<Group>> _groupsOfCells = new HashMap<Cell, Set<Group>>();
	private HashMap<String,Group> _groups;
	private HashMap<String,Table> _tables;

	/**
	 * このシートを持っているBookオブジェクトへの参照
	 */
	private Book _book;
	/**
	 * シート名のパターン文字列
	 */
	static final String SHEET_NAME_PATTERN = NamePatterns.SHEET_NAME;
	/**
	 * シート名の正規表現パターン
	 */
	private static Pattern _sheetNamePattern = Pattern.compile(SHEET_NAME_PATTERN);

	@SuppressWarnings("unused")
	private Sheet() {}

	/**
	 * シート名およびブックを指定してシートを作成します。
	 * @param sheetName シート名
	 * @param _book このブックが属するBookオブジェクト
	 * @throws IllegalArgumentException シート名が正しくない場合
	 */
	public Sheet(String sheetName, Book book) throws IllegalArgumentException{
		super();

		// 正しいシート名かチェック
		validateSheetName(sheetName);

		this._name = sheetName;
		this._cells = new HashMap<String, Cell>();
		this._groups = new HashMap<String, Group>();
		this._tables = new HashMap<String, Table>();
		this._book = book;
	}

	/**
	 * シート名およびブック、MathContextオブジェクトを指定してシートを作成します。
	 * @param sheetName シート名
	 * @param _book このブックが属するBookオブジェクト
	 * @param _mc このシートの計算時にデフォルトで使用するMathContextオブジェクト
	 * @throws IllegalArgumentException シート名が正しくない場合か、有効桁数が1000を超える場合
	 */
	public Sheet (String sheetName, Book book, MathContext mc) throws IllegalArgumentException  {
		this(sheetName, book);
		this._mc = Limits.checkPrecision(mc);
	}


	/**
	 * シート名を返します。
	 * @return シート名
	 */
	public String getName() {
		return _name;
	}

	/**
	 * このシートのラベルを返します。
	 * @return ラベル。付けていなければ空の文字列
	 */
	public String getLabel() {
		return _label;
	}

	/**
	 * このシートにラベルを付けます。ラベルは説明のための文字列で、計算には使いません。
	 * @param label ラベル
	 * @return このオブジェクトへの参照
	 */
	public Sheet setLabel(String label) {
		this._label = Objects.requireNonNull(label, "Label cannot be null");
		return this;
	}

	/**
	 * シート名を変更します。{@link Book#renameSheet(String, String)} と同じです。
	 * @param sheetName 新しいシート名
	 * @throws IllegalArgumentException シート名が正しくない場合
	 */
	public void setName(String sheetName) throws IllegalArgumentException  {
		// 正しいシート名かチェック
		validateSheetName(sheetName);
		if (_book.sheetExists(this)) {
			_book.renameSheet(_name, sheetName);
		} else {
			// ブックから削除されたシート
			changeName(sheetName);
		}
	}

	/**
	 * 名前だけを変えます。ブックの一覧と参照の登録は、呼び出し側で直してください。
	 */
	void changeName(String sheetName) {
		this._name = sheetName;
	}

	/**
	 * このシートが属するBookオブジェクトを返します
	 * @return このシートが属するBookオブジェクト
	 */
	public Book getBook() {
		return this._book;
	}

	/**
	 * このシートのデフォルトMathContextオブジェクトを返します
	 * @return このシートのデフォルトMathContextオブジェクト
	 */
	public MathContext getMathContext() {
		return this._mc;
	}

	/**
	 * このシートのデフォルトMathContextオブジェクトを指定します
	 * @param _mc このシートのデフォルトMathContextオブジェクト。有効桁数は1000以下か、0(無制限)
	 * @throws IllegalArgumentException 有効桁数が1000を超える場合
	 */
	public void setMathContext(MathContext mc) {
		this._mc = Limits.checkPrecision(mc);

		// 再計算が有効である場合、このシートのすべての式セルを再計算する
		Calculator calculator = _book.getCalculator();
		if (calculator.isRecalcEnable()) {
			calculator.recalcDisable();
			for (Cell cell: allCells()) {
				if (cell.getCellType() == CellType.FORMULA) {
					cell.setStatus(CellStatus.REQUIRE_CALCULATION);
				}
			}
			calculator.recalcEnable();
		}
	}

	/**
	 * 指定した名前のセルがシートに存在する場合、Trueを返します。テーブルの中のセル(<code>t#R1C1</code>)も調べます
	 * @param cellName 存在を確認するセル名
	 * @return 存在する場合true、そうでない場合false
	 * @throws IllegalArgumentException セル名が完全修飾セル名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	public boolean cellExists(String cellName) throws IllegalArgumentException {
		String shortName = getShortName(cellName);
		if (this._cells.containsKey(shortName)) {
			return true;
		}
		try {
			return getCellFromTablesCell(shortName) != null;
		} catch (NumberFormatException e) {
			// 行番号・列番号が大きすぎて int で読めない
			return false;
		}
	}

	/**
	 * 指定したセルオブジェクトがシートに存在する場合、Trueを返します。テーブルの中のセルも調べます
	 * @param cell 存在を確認するセルオブジェクト
	 * @return 存在する場合true、そうでない場合false
	 */
	public boolean cellExists(Cell cell) {
		return cell != null && holds(cell);
	}

	/**
	 * シートにセルを追加します。<br>
	 * すでに存在するセル名が指定された場合、既存のセルオブジェクトを返します。
	 * @param cellName セル名
	 * @return セルオブジェクト
	 * @throws IllegalArgumentException セル名が完全修飾セル名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	public Cell addCell(String cellName) {
		return addCell(cellName, false);
	}


	/**
	 * シートにセルを追加します。forTableCellがtrueの場合、テーブル作成用のセル名が使えます<br>
	 * すでに存在するセル名が指定された場合、既存のセルオブジェクトを返します。
	 * @param cellName セル名
	 * @param forTableCell テーブル作成のためのセル作成の場合true、そうでない場合false
	 * @return セルオブジェクト
	 * @throws IllegalArgumentException セル名が完全修飾セル名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	Cell addCell(String cellName, boolean forTableCell) {
		String shortName = getShortName(cellName);
		// セルを追加
		if (this._cells.containsKey(shortName)) {
			// すでに存在するセル名が指定された場合、既存のセルオブジェクトを返す
			return this._cells.get(shortName);
		} else {
			// そうでない場合、新しいセルを作成し、返す
			_book.reserveCells(1, 1);
			Cell cell = new PlainCell(shortName, this, forTableCell);
			this._cells.put(shortName, cell);
			return cell;
		}

	}

	/**
	 * 引数で指定したセル名を持つセルオブジェクトを返します。
	 * @param cellName セル名
	 * @return セルオブジェクト
	 */
	public Cell getCell(String cellName) {

		String shortName = getShortName(cellName);
		// 普通のセルから探す
		if (this._cells.containsKey(shortName)) {
			return this._cells.get(shortName);
		}
		// 見つからなかったらテーブルから探す
		Cell tableCell = getCellFromTablesCell(shortName);
		if(tableCell != null) {
			return tableCell;
		}
		// セルが存在しなかった場合、例外をスロー
		throw new ReferenceNotFoundException("cellname " + cellName + " is not found");
	}

	/**
	 * 指定したセルオブジェクトが、いまこのシートにあるかを返します。テーブルの中のセルも調べます。
	 */
	boolean holds(Cell cell) {
		try {
			return getCell(cell.getName()) == cell;
		} catch (ReferenceNotFoundException e) {
			return false;
		}
	}

	/**
	 * すでにあるセルに値をまとめて入れ、入れたセルに依存するセルを1回だけ再計算します(DESIGN.md 3.19)。<br>
	 * セルはシート名を付けない名前(<code>price</code>、<code>rates#R2C1</code>)で指定します。<br>
	 * 値には、整数・<code>BigInteger</code>・<code>BigDecimal</code>・<code>double</code>・<code>float</code>・<code>String</code>・
	 * <code>Boolean</code>・<code>LocalDate</code>・<code>LocalDateTime</code>・<code>Value</code> を渡せます。文字列から型は推測しません。
	 * <code>null</code> か <code>Value.Empty</code> を渡すと空にします(<code>Map.of</code> は <code>null</code> を受け付けません)。<br>
	 * ないセル、式の入ったセル、使えない値などの誤りが1つでもあれば、何も変えずに、すべての誤りを持つ例外を投げます。<br>
	 * 再計算を止めている間(<code>recalcDisable()</code>)は、値を入れるだけで計算しません。
	 * @param values セルの名前と、入れる値
	 * @return このオブジェクトへの参照
	 * @throws InvalidValuesException 誤りがある場合
	 */
	public Sheet setValues(Map<String, ?> values) {
		ValueSetter.setValues(this, values);
		return this;
	}

	private Cell getCellFromTablesCell(String tableCellName) {
		if (!Table.isValidTableNameWithAddress(tableCellName)) {
			return null;
		}
		int sharpIndex = tableCellName.lastIndexOf('#');
		String tableName = tableCellName.substring(0, sharpIndex + 1);
		String[] address = tableCellName.substring(sharpIndex + 2).split("[RrCc]"); 
		int rowPos = Integer.parseInt(address[0]);
		int colPos = Integer.parseInt(address[1]);
		Table targetTable = _tables.get(tableName);
		if (targetTable != null) {
			// 行番号・列番号は1から。0や範囲の外のセルはない(TODO #1)
			if ((1 <= colPos) && (colPos <= targetTable.getColSize()) && (1 <= rowPos) && (rowPos <= targetTable.getRowSize())) {
				return _tables.get(tableName).getCell(rowPos, colPos);
			}
		}
		return null;
	}
	
	
	/**
	 * このシートのすべてのセルを返します。テーブルの中のセルも含みます(DESIGN.md 3.26)。<br>
	 * 並びはセル名の順です。
	 * @return シートのすべてのセル(変更できない)
	 */
	public List<Cell> getCells() {
		return List.copyOf(cellsByName().values());
	}

	/**
	 * このシートのすべてのセルの名前(完全修飾セル名ではないセル名)を返します。テーブルの中のセルも含みます(DESIGN.md 3.26)。<br>
	 * 並びは名前の順で、<code>getCells()</code>と同じです。
	 * @return シートのすべてのセルの名前(変更できない)
	 */
	public List<String> getCellNames() {
		return List.copyOf(cellsByName().keySet());
	}

	/**
	 * このシートのすべてのセルを、名前の順に並べて返します。
	 */
	private SortedMap<String, Cell> cellsByName() {
		SortedMap<String, Cell> cells = new TreeMap<String, Cell>();
		for (Cell cell : allCells()) {
			cells.put(cell.getName(), cell);
		}
		return cells;
	}

	/**
	 * このシートに、値がエラーのセルがあるかを返します。テーブルの中のセルも調べます(DESIGN.md 3.14)。
	 * @return 値がエラーのセルがある場合true、なければfalse
	 */
	public boolean containsErrorCell() {
		for (Cell cell : allCells()) {
			if (cell.getValue() instanceof Value.Error) {
				return true;
			}
		}
		return false;
	}

	/**
	 * このシートの、値がエラーのセルを返します。テーブルの中のセルも含みます(DESIGN.md 3.14)。<br>
	 * 呼ばれたときに全セルを調べます。並びは完全修飾セル名の順です。
	 * 再計算を止めている間は、計算し直す前の値で調べます。
	 * @return 値がエラーのセル。なければ空のリスト
	 */
	public List<Cell> getErrorCells() {
		List<Cell> errorCells = new ArrayList<Cell>();
		for (Cell cell : allCells()) {
			if (cell.getValue() instanceof Value.Error) {
				errorCells.add(cell);
			}
		}
		errorCells.sort(null);
		return errorCells;
	}

	/**
	 * このシートの、値がエラーのセルのうち、そのセルでエラーが起きたもの(エラーの元のセル)だけを返します(DESIGN.md 3.14)。<br>
	 * ほかのセルから伝わったエラーのセルは含みません。直すべきセルを探すときに使います。並びは完全修飾セル名の順です。
	 * @return エラーの元のセル。なければ空のリスト
	 */
	public List<Cell> getErrorOriginCells() {
		List<Cell> originCells = new ArrayList<Cell>();
		for (Cell cell : getErrorCells()) {
			if (isErrorOrigin(cell)) {
				originCells.add(cell);
			}
		}
		return originCells;
	}

	/**
	 * セルの値が、そのセルで起きたエラーかどうかを返します。
	 */
	static boolean isErrorOrigin(Cell cell) {
		return cell.getValue() instanceof Value.Error error
				&& cell.getFullyQualifiedName().equals(error.origin());
	}

	/**
	 * このシートのセルの数を、テーブルの中のセルも含めて返します。
	 */
	long cellCount() {
		long count = this._cells.size();
		for (Table table : this._tables.values()) {
			count += (long) table.getRowSize() * table.getColSize();
		}
		return count;
	}

	/**
	 * このシートのセルを、テーブルの中のセルも含めて返します。
	 */
	List<Cell> allCells() {
		List<Cell> cells = new ArrayList<Cell>(this._cells.values());
		for (Table table : this._tables.values()) {
			cells.addAll(table.getCells());
		}
		return cells;
	}

	/**
	 * セル名を変更します<br>
	 * 変更対象のセルが存在しない場合、ReferenceNotFoundExceptionが発生します。<br>
	 * 変更後のセル名を持つセルがすでに存在していた場合、そのセルオブジェクトは削除されます。<br>
	 * グループに入っているセルは、名前を変えてもグループに入ったままです。<br>
	 * 前の名前を使っている式は、ほかのシートの式も含めて、新しい名前に書き換えます(DESIGN.md 3.22)。
	 * @param cellName 変更対象のセル名
	 * @param newCellName 変更後のセル名
	 */
	public void renameCell(String cellName, String newCellName) {
		_book.getCalculator().completing(() -> renameCellWithRecalc(cellName, newCellName));
	}

	private void renameCellWithRecalc(String cellName, String newCellName) {

		String shortCellName, shortNewCellName;
		shortCellName = getShortName(cellName);
		shortNewCellName = getShortName(newCellName);

		// セルが存在しなかったらエラー
		if (! this._cells.containsKey(shortCellName)) {
			throw new ReferenceNotFoundException("cellname " + cellName + "is not found");
		}

		// 変更前と変更後の名前が同じだったら何もしない
		if (shortCellName.equals(shortNewCellName)) {
			return;
		}
		// 変更後の名前のセルは、なくなる
		if (this._cells.containsKey(shortNewCellName)) {
			deleteCell(this._cells.get(shortNewCellName));
		}

		// Cellオブジェクトの名前を変更
		Cell cell = this._cells.get(shortCellName);
		Resolver resolver = _book.getResolver();
		String oldFullName = cell.getFullyQualifiedName();
		List<Cell> directReferencingCells = new ArrayList<Cell>(resolver.getDirectReferencingCells(cell));
		Set<Cell> oldReferenceCells = resolver.getReferencingCells(cell);
		boolean isTableCell = Table.isValidTableNameWithAddress(shortCellName);
		cell.setName(shortNewCellName, isTableCell);

		// _cells上の管理をnewCellNameに変える
		this._cells.put(shortNewCellName, this._cells.get(shortCellName));
		this._cells.remove(shortCellName);
		// このセルで起きたエラーなら、元のセルの名前を新しい名前にする(DESIGN.md 3.14)
		if (cell.getValue() instanceof Value.Error error && (getName() + "!" + shortCellName).equals(error.origin())) {
			cell.setValue(new Value.Error(error.kind(), cell.getFullyQualifiedName(), error.message(), error.position()));
		}

		// 前の名前を使っている式を書き換える
		for (Cell referencingCell : directReferencingCells) {
			referencingCell.rewriteReferences(name -> resolver.getReferenceName(referencingCell, name).equals(oldFullName)
					? renamedReference(referencingCell, name, cell) : name);
			referencingCell.renewReferences();
		}

		// このセルの入ったグループを参照しているセルを再計算する
		for (Group group : this._groups.values()) {
			if (group.contains(cell)) {
				group.membersChanged();
			}
		}

		// リネーム前のセルを参照していたセル(式を書き換えた)およびリネーム後のセルを参照しているセル(参照エラーだったのが直る)を再計算
		Calculator calculator = _book.getCalculator();
		calculator.recalcReferencingCells(oldReferenceCells);
		calculator.recalcReferencingCells(cell);
	}

	/**
	 * 名前を変えたセルへの参照の、新しい書き方を返します。シート名は、前の書き方に付いていれば付けます。<br>
	 * 名前だけでは別の意味になる(真偽値になる、またはテーブルの中の式でそのテーブルのセルを指す)ときも付けます。
	 * @param referencingCell 参照している式を持つセル
	 * @param oldReference 前の書き方
	 * @param renamed 名前を変えたセル
	 */
	private static String renamedReference(Cell referencingCell, String oldReference, Cell renamed) {
		String newName = renamed.getName();
		boolean readAsOther = !FormulaParser.isReadAsReference(newName)
				|| (referencingCell instanceof TableCell && Table.isValidAddressName(newName));
		return oldReference.contains("!") || readAsOther ? renamed.getFullyQualifiedName() : newName;
	}

	/**
	 * セルを削除します<br>
	 * グループに入っているセルは、グループからも削除します。このセルを参照していたセルは、参照のエラーになります。<br>
	 * 指定したセルがシートに存在しない場合、何もしません。テーブルの中のセルは削除できないので、何もしません。
	 * @param cell 削除するセルオブジェクト
	 */
	public void deleteCell(Cell cell) {
		// 同じ名前の、別のセルを消さないようにする
		if (this._cells.get(cell.getName()) != cell) {
			return;
		}
		this._cells.remove(cell.getName());
		Calculator calculator = this.getBook().getCalculator();
		calculator.completing(() -> {
			deleteReferences(List.of(cell));
			calculator.recalcReferencingCells(
					new ArrayList<Cell>(this.getBook().getResolver().getDirectReferencingCells(cell)));
		});
	}

	/**
	 * セルを削除します<br>
	 * グループに入っているセルは、グループからも削除します。このセルを参照していたセルは、参照のエラーになります。<br>
	 * 指定したセルがシートに存在しない場合、何もしません。テーブルの中のセルは削除できないので、何もしません。
	 * @param cellName 削除するセルのセル名
	 * @throws IllegalArgumentException 完全修飾セル名を指定した際に、シート名がこのシートの名前と異なる場合
	 */
	public void deleteCell(String cellName) throws IllegalArgumentException {

		// 完全修飾セル名が渡された場合、シート名がこのシートと異なるならエラー
		Cell cell = this._cells.get(getShortName(cellName));
		if (cell != null) {
			deleteCell(cell);
		}
	}

	/**
	 * シートから消えるセルについて、式の中の参照の登録を取り消し、グループからも削除します。
	 */
	private void deleteReferences(Collection<Cell> cells) {
		// 消えるセルの式が、ほかのセルの値が変わったときに計算されないようにする
		for (Cell cell : cells) {
			cell.removeReferenceFromResolver();
		}
		for (Group group : this._groups.values()) {
			group.deleteCells(cells);
		}
	}

	/**
	 * （完全修飾セル名でない）セル名を得ます。
	 * @param cellName 確認するセル名
	 * @throws IllegalArgumentException セル名が完全修飾セル名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	private String getShortName(String cellName) throws IllegalArgumentException {
		if (cellName.contains("!")) {
			// cellNameが完全修飾セル名である場合、シート名をチェック
			int delimiterIndex = cellName.indexOf("!");
			String argSheetName = cellName.substring(0, delimiterIndex);
			if (! argSheetName.equals(_name)) {
				throw new IllegalArgumentException("Invalid Sheetname " + argSheetName);
			}
			// シート名がこのシートと同じならセル名部分を返す
			return cellName.substring(delimiterIndex + 1);
		} else {
			// 完全修飾セル名で無いならそのまま返す
			return cellName;
		}

	}
	/**
	 * 指定した名前のグループがシートに存在する場合、Trueを返します
	 * @param groupName 存在を確認するグループ名
	 * @return 存在する場合true、そうでない場合false
	 * @throws IllegalArgumentException グループ名が完全修飾グループ名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	public boolean groupExists(String groupName) {
		return this._groups.containsKey(getShortName(groupName));
	}

	/**
	 * 指定したグループオブジェクトがシートに存在する場合、Trueを返します
	 * @param group 存在を確認するグループオブジェクト
	 * @return 存在する場合true、そうでない場合false
	 */
	public boolean groupExists(Group group) {
		return this._groups.containsValue(group);
	}

	/**
	 * シートにグループを追加します
	 * @param groupName グループ名
	 * @return グループオブジェクト
	 * @throws IllegalArgumentException グループ名が完全修飾セル名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	public Group addGroup(String groupName) {

		String shortGroupName = getShortName(groupName);
		// すでに存在するグループ名が指定された場合、既存のグループオブジェクトを返す
		if (this._groups.containsKey(shortGroupName)) {
			return this._groups.get(shortGroupName);
		} else {
			// そうでない場合、新しいグループを作成
			Group group = new Group(shortGroupName, this);
			this._groups.put(shortGroupName, group);

			// このグループを参照している(そして参照できていなかった)セルがある場合、それらのセルを再計算する
			recalcReferencingCell(group);
			return group;
		}

	}

	/**
	 * 引数で指定したグループ名を持つグループオブジェクトを返します。
	 * @param groupName グループ名
	 * @return グループオブジェクト
	 * @throws ReferenceNotFoundException 指定した名前のグループが存在しない場合
	 * @throws IllegalArgumentException グループ名が完全修飾セル名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	public Group getGroup(String groupName) throws ReferenceNotFoundException {

		String shortGroupName = getShortName(groupName);
		// 指定されたグループを返す
		if (this._groups.containsKey(shortGroupName)) {
			return this._groups.get(shortGroupName);
		} else {
			// グループが存在しなかった場合、例外をスロー
			throw new ReferenceNotFoundException("groupname " + groupName + " is not found");
		}
	}

	/**
	 * このシートが保持しているすべてのグループへの参照を返します
	 * @return シートが保持しているすべてのグループへの参照
	 */
	public Set<Group> getGroups() {

		return new LinkedHashSet<Group>(_groups.values());

	}

	/**
	 * 指定したセルの入っているグループを返します。
	 */
	Collection<Group> getGroupsOf(Cell cell) {
		return _groupsOfCells.getOrDefault(cell, Set.of());
	}

	/**
	 * グループにセルが入ったことを記録します。シートから削除されたグループなら、何もしません。
	 */
	void memberAdded(Group group, Cell cell) {
		if (this._groups.get(group.getName()) == group) {
			_groupsOfCells.computeIfAbsent(cell, key -> new LinkedHashSet<Group>(2)).add(group);
		}
	}

	/**
	 * グループからセルが取り除かれたことを記録します。
	 */
	void memberRemoved(Group group, Cell cell) {
		Set<Group> groups = _groupsOfCells.get(cell);
		if (groups != null && groups.remove(group) && groups.isEmpty()) {
			_groupsOfCells.remove(cell);
		}
	}

	/**
	 * グループを削除します<br>
	 * 指定したグループが存在しない場合、何もしません。
	 * @param group 削除するグループ
	 */
	public void deleteGroup(Group group) {
		Group removed = this._groups.remove(group.getName());
		if (removed != null) {
			for (Cell cell : removed.getCells()) {
				memberRemoved(removed, cell);
			}
		}
		// このグループを参照していた(そして参照できなくなる)セルがある場合、それらのセルを再計算する
		recalcReferencingCell(group);
	}

	/**
	 * グループを削除します<br>
	 * 指定したグループがシートに存在しない場合、何もしません。
	 * @param groupName 削除するグループのグループ名
	 * @throws IllegalArgumentException グループ名が完全修飾セル名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	public void deleteGroup(String groupName) {

		String shortGroupName = getShortName(groupName);
		if (this._groups.containsKey(shortGroupName)) {
			deleteGroup(_groups.get(shortGroupName));
		}

	}



	/**
	 * 指定した名前のテーブルがシートに存在する場合、Trueを返します
	 * @param tableName テーブル名
	 * @return 存在する場合true、そうでない場合false
	 * @throws IllegalArgumentException テーブル名が完全修飾テーブル名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	public boolean tableExists(String tableName) {
		return this._tables.containsKey(getShortName(tableName));
	}

	/**
	 * 指定したテーブルオブジェクトがシートに存在する場合、trueを返します
	 * @param table 存在を確認するテーブルオブジェクト
	 * @return 存在する場合true、そうでない場合false
	 */
	public boolean tableExists(Table table) {
		return this._tables.containsValue(table);
	}

	/**
	 * シートにテーブルを追加します
	 * @param tableName テーブル名
	 * @param rowSize このテーブルの行数
	 * @param colSize このテーブルの列数
	 * @return テーブルオブジェクト
	 */
	public Table addTable(String tableName, int rowSize, int colSize) {

		String shortTableName = getShortName(tableName);
		// すでに存在するテーブル名が指定された場合、既存のテーブルオブジェクトを返す
		if (this._tables.containsKey(shortTableName)) {
			return this._tables.get(shortTableName);
		} else {
			// そうでない場合、新しいテーブルを作成
			Table table = new Table(shortTableName, rowSize, colSize, this);
			this._tables.put(shortTableName, table);

			// このテーブルを参照している(そして参照できていなかった)セルがある場合、それらのセルを再計算する
			table.cellsAdded(table.getCells());
			return table;
		}
	}

	/**
	 * 指定したテーブル名を持つテーブルオブジェクトを返します。
	 * @param tableName テーブル名
	 * @return テーブルオブジェクト
	 * @throws ReferenceNotFoundException 指定した名前のテーブルが存在しない場合
	 * @throws IllegalArgumentException テーブル名が完全修飾セル名であり、そのシート名部分がこのシートの名前と異なる場合
	 */
	public Table getTable(String tableName) throws ReferenceNotFoundException {

		String shortTableName = getShortName(tableName);
		// 指定されたグループを返す
		if (this._tables.containsKey(shortTableName)) {
			return this._tables.get(shortTableName);
		} else {
			// グループが存在しなかった場合、例外をスロー
			throw new ReferenceNotFoundException("tablename " + tableName + " is not found");
		}

	}

	/**
	 * このシートが保持しているすべてのテーブルへの参照を返します
	 * @return シートが保持しているすべてのテーブルへの参照
	 */
	public Set<Table> getTables() {
		return new LinkedHashSet<Table>(_tables.values());
	}


	/**
	 * テーブルを削除します。グループに入っているテーブルの中のセルは、グループからも削除します。<br>
	 * 指定したテーブルが存在しない場合、何もしません。
	 * @param table テーブルオブジェクト
	 */
	public void deleteTable(Table table) {
		if (this._tables.get(table.getName()) != table) {
			return;
		}
		this._tables.remove(table.getName());
		_book.getCalculator().completing(() -> deleteCellsOf(table));
	}

	private void deleteCellsOf(Table table) {
		Collection<Cell> cells = table.getCells();
		deleteReferences(cells);
		// このテーブルを参照していた(そして参照できなくなる)セルがある場合、それらのセルを再計算する
		Resolver resolver = this.getBook().getResolver();
		Set<Cell> referencingCells = resolver.getReferencingCells(table);
		for (Cell cell : cells) {
			// グループからは上で取り除き、範囲で参照しているセルはもう集めてある
			referencingCells.addAll(resolver.getSingleReferencingCells(cell));
		}
		this.getBook().getCalculator().recalcReferencingCells(referencingCells);
	}


	/**
	 * テーブルを削除します。グループに入っているテーブルの中のセルは、グループからも削除します。<br>
	 * 指定したテーブルが存在しない場合、何もしません。
	 * @param tableName テーブル名
	 */
	public void deleteTable(String tableName) {

		Table table = this._tables.get(getShortName(tableName));
		if (table != null) {
			deleteTable(table);
		}

	}



	/**
	 * 渡された文字列がシート名として正しいかチェックします。<br>
	 * 正しくない場合、例外がスローされます。
	 * @param sheetName チェックするシート名
	 * @throws IllegalArgumentException シート名として正しくない場合
	 */
	private void validateSheetName(String sheetName) throws IllegalArgumentException {
		if (! isValidSheetName(sheetName)) {
			throw new IllegalArgumentException("invalid sheet _name \"" + sheetName + "\"");
		}
	}

	/**
	 * 渡された文字列がシート名として正しいかチェックします。
	 * @param sheetName チェックするシート名
	 * @return 渡された文字列がシート名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidSheetName(String sheetName) {
		return _sheetNamePattern.matcher(sheetName).matches();
	}

	/**
	 * 指定したグループを参照しているセルを再計算します
	 * @param group チェックするグループ
	 */
	private void recalcReferencingCell(Group group) {
		_book.getCalculator().recalcReferencingCells(_book.getResolver().getReferencingCells(group));
	}

	/* (非 Javadoc)
	 * @see java.lang.Comparable#compareTo(java.lang.Object)
	 */
	public int compareTo(Sheet o) {
		return this.getName().compareTo(o.getName());
	}

	/* (非 Javadoc)
	 * @see java.lang.Object#toString()
	 */
	@Override
	public String toString() {
		// TODO 自動生成されたメソッド・スタブ
		return super.toString();
	}

}
