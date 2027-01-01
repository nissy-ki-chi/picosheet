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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.internal.InputAccess;


/**
 * 複数のシートを持つことのできる"ブック"です。<br>
 * シートの保持だけでなく、保持しているシートの自動再計算の制御やセル間の参照関係を維持する機能も保持しています。
 * @author yusuke nishikawa
 *
 */
public class Book {


	/**
	 * ブック名
	 */
	private String _name;
	/**
	 * 計算機オブジェクト
	 */
	private Calculator _calculator;
	/**
	 * セル参照解決オブジェクト
	 */
	private Resolver _resolver;
	/**
	 * このブックが持つシートのMap
	 */
	private HashMap<String, Sheet> _sheets = new HashMap<String, Sheet>();
	/**
	 * このブックの関数の一覧(DESIGN.md 2.6、#34)
	 */
	private final FunctionRegistry _functions;
	/**
	 * メモリと時間の上限(DESIGN.md 3.28)
	 */
	private final BookLimits _limits;
	/**
	 * セルの数。削除したセルは引かないので、実際の数より多いことがある
	 */
	private long _cellCount = 0;
	/**
	 * ラベル
	 */
	private String _label = "";


	/**
	 * ブック名のパターン文字列
	 */
	static final String BOOK_NAME_PATTERN = "[a-zA-Z_][a-zA-Z0-9_]*";
	/**
	 * ブック名の正規表現パターン
	 */
	private static Pattern _bookNamePattern = Pattern.compile(BOOK_NAME_PATTERN);


	static {
		// TextReader が、公開していない処理を呼べるようにする
		InputAccess.register(ValueSetter::setInput);
	}

	@SuppressWarnings("unused")
	private Book() {
		this._functions = null;
		this._limits = null;
	}

	/**
	 * ブック名を指定してブックを作成します
	 * @param bookName ブック名
	 * @throws IllegalArgumentException ブック名が正しくない場合
	 */
	public Book(String bookName) throws IllegalArgumentException {
		this(bookName, FunctionRegistry.withBuiltins());
	}

	/**
	 * ブック名と、使える関数を指定してブックを作成します。
	 * @param bookName ブック名
	 * @param functions 関数の一覧。写して使うので、あとから変えてもこのブックには影響しません
	 * @throws IllegalArgumentException ブック名が正しくない場合
	 */
	public Book(String bookName, FunctionRegistry functions) throws IllegalArgumentException {
		this(bookName, functions, BookLimits.DEFAULT);
	}

	/**
	 * ブック名と、メモリと時間の上限を指定してブックを作成します。
	 * @param bookName ブック名
	 * @param limits 上限
	 * @throws IllegalArgumentException ブック名が正しくない場合
	 */
	public Book(String bookName, BookLimits limits) throws IllegalArgumentException {
		this(bookName, FunctionRegistry.withBuiltins(), limits);
	}

	/**
	 * ブック名と、使える関数と、メモリと時間の上限を指定してブックを作成します。
	 * @param bookName ブック名
	 * @param functions 関数の一覧。写して使うので、あとから変えてもこのブックには影響しません
	 * @param limits 上限
	 * @throws IllegalArgumentException ブック名が正しくない場合
	 */
	public Book(String bookName, FunctionRegistry functions, BookLimits limits) throws IllegalArgumentException {

		// ブック名のチェック
		validateBookName(bookName);

		this._name = bookName;
		this._functions = functions.copy();
		this._limits = Objects.requireNonNull(limits, "Limits cannot be null");
		this._calculator = new Calculator(this);
		this._resolver = new Resolver(this);
	}


	/**
	 * ブック名を返します
	 * @return ブック名
	 */
	public String getName(){
		return this._name;
	}

	/**
	 * ブック名をセットします
	 * @param bookName ブック名
	 * @throws IllegalArgumentException ブック名が正しくない場合
	 */
	public void setName(String bookName) {
		// ブック名のチェック
		validateBookName(bookName);
		this._name = bookName;
	}

	/**
	 * このブックのラベルを返します。
	 * @return ラベル。付けていなければ空の文字列
	 */
	public String getLabel() {
		return _label;
	}

	/**
	 * このブックにラベルを付けます。ラベルは説明のための文字列で、計算には使いません。
	 * @param label ラベル
	 * @return このオブジェクトへの参照
	 */
	public Book setLabel(String label) {
		this._label = Objects.requireNonNull(label, "Label cannot be null");
		return this;
	}

	/**
	 * このブックの、メモリと時間の上限を返します。
	 * @return 上限
	 */
	public BookLimits getLimits() {
		return _limits;
	}

	/**
	 * セルを増やす前に、上限を超えないことを確かめます(DESIGN.md 3.28)。<br>
	 * 削除のたびに引くと漏れやすいので、増えた数だけを数えておき、上限に届いたときに実際の数を数え直します。
	 * @param rows 増やす行数。セル1つなら1
	 * @param columns 1行ごとに増やすセルの数。セル1つなら1
	 * @throws LimitExceededException 上限を超える場合。ブックは変わらない
	 */
	void reserveCells(long rows, long columns) {
		// rows も columns も int の範囲なので、掛けてもあふれない
		long added = rows * columns;
		if (added > _limits.maxCells() - _cellCount) {
			_cellCount = 0;
			for (Sheet sheet : this._sheets.values()) {
				_cellCount += sheet.cellCount();
			}
			if (added > _limits.maxCells() - _cellCount) {
				throw new LimitExceededException(LimitExceededException.Kind.CELLS, _limits.maxCells());
			}
		}
		_cellCount += added;
	}

	/**
	 * 計算オブジェクトを返します。
	 * @return 計算オブジェクト
	 */
	Calculator getCalculator() {
		return this._calculator;
	}

	/**
	 * リゾルバを返します。パッケージの中だけで使います(DESIGN.md 3.15)。
	 * @return リゾルバ
	 */
	Resolver getResolver() {
		return this._resolver;
	}

	/**
	 * 完全な名前(シート名!セル名)で指定したセルを返します。テーブルのセル(<code>s1!t#R1C2</code>)も指定できます。<br>
	 * 指定したシートかセルが存在しない場合、ReferenceNotFoundExceptionが発生します。
	 * @param fullyQualifiedCellName セルの完全な名前
	 * @return セル
	 * @throws IllegalArgumentException 名前にシート名が付いていない場合
	 */
	public Cell getCell(String fullyQualifiedCellName) {
		Objects.requireNonNull(fullyQualifiedCellName, "Cell name cannot be null");
		int separator = fullyQualifiedCellName.indexOf('!');
		if (separator < 0) {
			throw new IllegalArgumentException("Cell name must be fully qualified (sheet!cell): " + fullyQualifiedCellName);
		}
		return getSheet(fullyQualifiedCellName.substring(0, separator)).getCell(fullyQualifiedCellName.substring(separator + 1));
	}

	/**
	 * すでにあるセルに値をまとめて入れ、入れたセルに依存するセルを1回だけ再計算します(DESIGN.md 3.19)。<br>
	 * セルは完全な名前(<code>main!price</code>、<code>main!rates#R2C1</code>)で指定します。<br>
	 * 値には、整数・<code>BigInteger</code>・<code>BigDecimal</code>・<code>double</code>・<code>float</code>・<code>String</code>・
	 * <code>Boolean</code>・<code>LocalDate</code>・<code>LocalDateTime</code>・<code>Value</code> を渡せます。文字列から型は推測しません。
	 * <code>null</code> か <code>Value.Empty</code> を渡すと空にします(<code>Map.of</code> は <code>null</code> を受け付けません)。<br>
	 * ないセル、式の入ったセル、使えない値などの誤りが1つでもあれば、何も変えずに、すべての誤りを持つ例外を投げます。<br>
	 * 再計算を止めている間(<code>recalcDisable()</code>)は、値を入れるだけで計算しません。
	 * @param values セルの名前と、入れる値
	 * @return このオブジェクトへの参照
	 * @throws InvalidValuesException 誤りがある場合
	 */
	public Book setValues(Map<String, ?> values) {
		ValueSetter.setValues(this, values);
		return this;
	}

	/**
	 * このブックの関数の一覧を返します。<br>
	 * 組み込みの関数は最初から登録されています。関数を登録・削除すると、このブックの式で使えるようになります。
	 * 関数名は計算するときに探すので、登録や削除のあとに再計算すれば結果に反映されます。
	 * @return 関数の一覧
	 */
	public FunctionRegistry getFunctions() {
		return this._functions;
	}

	/**
	 * 指定した名前のシートがブックに存在する場合、Trueを返します。
	 * @param sheetName 存在を確認するシート名
	 * @return 存在する場合true、そうでない場合false
	 */
	public boolean sheetExists(String sheetName) {
		return this._sheets.containsKey(sheetName);
	}
	
	/**
	 * 指定したシートオブジェクトがブックに存在する場合、Trueを返します。
	 * @param sheet 存在を確認するシートオブジェクト
	 * @return 存在する場合true、そうでない場合false
	 */
	public boolean sheetExists(Sheet sheet) {
		return this._sheets.containsValue(sheet);
	}
	
	/**
	 * シートを追加します。<br>
	 * 指定したシート名がすでに存在する場合、既存のシートオブジェクトを返します。
	 * @param sheetName シート名
	 * @return 追加したシートオブジェクト
	 */
	public Sheet addSheet(String sheetName)   {
		// シートを追加する
		if (this._sheets.containsKey(sheetName)) {
			return this._sheets.get(sheetName);
		} else {
			Sheet sheet = new Sheet(sheetName, this);
			this._sheets.put(sheetName, sheet);
			// リゾルバのデフォルトシートに登録が無い場合、このシートをデフォルトシートにする
			if (this._resolver.getCurrentSheet() == null) {
				this._resolver.setCurrentSheet(sheet);
			}
			return sheet;
		}
	}


	/**
	 * このブックが保持するすべてのシートへの参照を返します
	 * @return このブックが保持するシートへの参照
	 */
	public List<Sheet> getSheets() {
		return new ArrayList<Sheet>(this._sheets.values());
	}

	/**
	 * このブックに、値がエラーのセルがあるかを返します。テーブルの中のセルも調べます(DESIGN.md 3.14)。
	 * @return 値がエラーのセルがある場合true、なければfalse
	 */
	public boolean containsErrorCell() {
		for (Sheet sheet : this._sheets.values()) {
			if (sheet.containsErrorCell()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * このブックの、値がエラーのセルを返します。テーブルの中のセルも含みます(DESIGN.md 3.14)。<br>
	 * 呼ばれたときに全セルを調べます。並びは完全修飾セル名の順です。
	 * @return 値がエラーのセル。なければ空のリスト
	 */
	public List<Cell> getErrorCells() {
		List<Cell> errorCells = new ArrayList<Cell>();
		for (Sheet sheet : this._sheets.values()) {
			errorCells.addAll(sheet.getErrorCells());
		}
		errorCells.sort(null);
		return errorCells;
	}

	/**
	 * このブックの、値がエラーのセルのうち、そのセルでエラーが起きたもの(エラーの元のセル)だけを返します(DESIGN.md 3.14)。<br>
	 * ほかのセルから伝わったエラーのセルは含みません。並びは完全修飾セル名の順です。
	 * @return エラーの元のセル。なければ空のリスト
	 */
	public List<Cell> getErrorOriginCells() {
		List<Cell> originCells = new ArrayList<Cell>();
		for (Sheet sheet : this._sheets.values()) {
			originCells.addAll(sheet.getErrorOriginCells());
		}
		originCells.sort(null);
		return originCells;
	}

	/**
	 * 既存のシートのシート名を変更します。<br>
	 * 変更対象のシートが存在しない場合、ReferenceNotFoundExceptionが発生します。<br>
	 * 変更後のシート名を持つシートがすでに存在していた場合、そのシートオブジェクトは削除されます。<br>
	 * 名前を変更したのがデフォルトシートだった場合、名前を変更してもデフォルトシートはそのシートのままです。<br>
	 * 前の名前を使っている式は、新しい名前に書き換えます(DESIGN.md 3.22)。
	 * @param sheetName 変更対象のシート名
	 * @param newSheetName 変更後のシート名
	 * @throws IllegalArgumentException 変更後のシート名が正しくない場合
	 */
	public void renameSheet(String sheetName, String newSheetName) {
		Sheet sheet = getSheet(sheetName);
		if (!Sheet.isValidSheetName(newSheetName)) {
			throw new IllegalArgumentException("invalid sheet name \"" + newSheetName + "\"");
		}
		// 変更前と変更後の名前が同じだったら何もしない
		if (sheetName.equals(newSheetName)) {
			return;
		}
		// 変更後の名前のシートは、なくなる
		Sheet overwritten = this._sheets.get(newSheetName);
		if (overwritten != null) {
			boolean isCurrent = _resolver.getCurrentSheet() == overwritten;
			removeSheet(overwritten);
			if (isCurrent) {
				_resolver.setCurrentSheet(sheet);
			}
		}

		// 前の名前と新しい名前を使っているセルと、このシートのセルは、参照の登録と値が変わる
		Set<Cell> changed = _resolver.getCellsReferencingSheet(sheetName);
		String prefix = sheetName + "!";
		for (Cell cell : changed) {
			cell.rewriteReferences(name -> name.startsWith(prefix) ? newSheetName + "!" + name.substring(prefix.length()) : name);
		}
		changed.addAll(_resolver.getCellsReferencingSheet(newSheetName));
		changed.addAll(sheet.allCells());

		this._sheets.remove(sheetName);
		sheet.changeName(newSheetName);
		this._sheets.put(newSheetName, sheet);

		for (Cell cell : changed) {
			cell.renewReferences();
		}
		// 計算し直さない、読めない式のエラーの、元のセルの名前を直す
		for (Cell cell : sheet.allCells()) {
			cell.renewErrorOrigin();
		}
		_calculator.recalcReferencingCells(changed);
	}

	/**
	 * 引数に指定したシートを削除します。<br>
	 * 指定したシートが存在しない場合、ReferenceNotFoundExceptionが発生します。<br>
	 * このシートを参照していた式は、参照のエラーになります。同じ名前のシートとセルを作ると直ります(DESIGN.md 3.22)。
	 * @param sheetName 削除対象のシート名
	 */
	public void deleteSheet(String sheetName) {
		Sheet sheet = getSheet(sheetName);
		removeSheet(sheet);
		Set<Cell> changed = _resolver.getCellsReferencingSheet(sheetName);
		for (Cell cell : changed) {
			cell.renewReferences();
		}
		_calculator.recalcReferencingCells(changed);
	}

	/**
	 * シートを一覧から除き、その中の式の参照の登録を取り消します。このシートを参照しているセルは、まだ計算し直しません。
	 */
	private void removeSheet(Sheet sheet) {
		this._sheets.remove(sheet.getName());
		// 消えるセルの式が、ほかのセルの値が変わったときに計算されないようにする
		for (Cell cell : sheet.allCells()) {
			cell.removeReferenceFromResolver();
		}
		// 削除したシートがデフォルトシートだった場合、デフォルトシートをnullにする。
		// デフォルトシートを前に消していると null なので、同じオブジェクトかどうかで比べる(#44)
		if (_resolver.getCurrentSheet() == sheet) {
			_resolver.setCurrentSheet(null);
		}
	}

	/**
	 * 引数に指定したシートオブジェクトを返します。<br>
	 * 指定したシートが存在しない場合、ReferenceNotFoundExceptionが発生します。
	 * @param sheetName シート名
	 * @return シートオブジェクト
	 */
	public Sheet getSheet(String sheetName) {
		// シートを返す
		if (this._sheets.containsKey(sheetName)) {
			return this._sheets.get(sheetName);
		} else {
			throw new ReferenceNotFoundException("no such sheet " + sheetName);
		}
	}



	/**
	 * ブックに対する自動再計算を有効にします。<br>
	 * 同時に、すべてのセルを再計算します。
	 */
	public void recalcEnable() {
		this._calculator.recalcEnable();
	}

	/**
	 * ブックに対する自動再計算を無効にします。<br>
	 */
	public void recalcDisable() {
		this._calculator.recalcDisable();
	}

	/**
	 * ブックに対する自動計算が有効か否かを返します。<br>
	 * @return 自動再計算が有効の場合true、無効の場合false
	 */
	public boolean isRecalcEnable() {
		return _calculator.isRecalcEnable();
	}

	/**
	 * 利用可能な関数名の配列を、大文字にして名前の順で返します。
	 * @return 関数名の配列
	 */
	public String[] getFunctionNames() {
		return _functions.names().toArray(new String[0]);
	}


	/**
	 * 渡された文字列がブック名として正しいかチェックします。<br>
	 * 正しくない場合、例外がスローされます。
	 * @param bookName チェックするシート名
	 * @throws IllegalArgumentException ブック名として正しくない場合
	 */
	private void validateBookName(String bookName) throws IllegalArgumentException {
		if (! isValidBookName(bookName)) {
			throw new IllegalArgumentException("invalid book name \"" + bookName + "\"");
		}
	}

	/**
	 * 渡された文字列がブック名として正しいかチェックします。
	 * @param bookName チェックするシート名
	 * @return 渡された文字列がブック名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidBookName(String bookName) {
		return _bookNamePattern.matcher(bookName).matches();
	}
}

