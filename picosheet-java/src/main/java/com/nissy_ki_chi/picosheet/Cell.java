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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

import com.nissy_ki_chi.picosheet.internal.DateTimes;
import com.nissy_ki_chi.picosheet.internal.Expr;
import com.nissy_ki_chi.picosheet.internal.Formula;
import com.nissy_ki_chi.picosheet.internal.FormulaParser;
import com.nissy_ki_chi.picosheet.internal.Limits;
import com.nissy_ki_chi.picosheet.internal.NamePatterns;


/**
 * 値の保持、他のセルの参照や計算を行う"セル"です。<br>
 *
 * セルにはいくつかの種類および状態があります。
 * セルの種類には空、数値、文字列、日時、式があります。種類の情報は<code>getCellType()</code>で得ることができます。<br>
 * セルの状態には計算必要、計算中、計算済みがあります。状態の情報は<code>getStatus()</code>で得ることができます。
 * エラーかどうかは、状態ではなく値(<code>Value.Error</code>)で分かります(DESIGN.md 3.14)。<br>
 *
 * セルの値は保持しているデータの種類や式の計算結果によって変化しますが、<code>getValue()</code>で得ることができるのはValue型オブジェクトです。
 * Value型オブジェクトはセルの値を表す不変のデータ型です。<br>
 *
 * セルは必ずいずれかのシートに属します。アプリケーションがセルオブジェクトを単体で作成することはできず、Sheetクラスの
 * <code>addCell()</code>メソッドによって作成します。
 *
 * @author yusuke nishikawa
 *
 */
public abstract class Cell implements Comparable<Cell> {

	/**
	 * 空の値。空のセルはすべてこのインスタンスを指す(DESIGN.md 2.4)
	 */
	protected static final Value EMPTY_VALUE = new Value.Empty();

	protected static final String EMPTY_LABEL = "";

	// セルの状態を表す
	public enum CellStatus {
		/**
		 * 再計算が必要であることを示すセルステータスです
		 */
		REQUIRE_CALCULATION,
		/**
		 * 計算中であることを示すセルステータスです。あるセルの計算処理中に参照したセルがこのステータスであった場合、一連の参照は循環参照しています。
		 */
		UNDER_CALCULATION,
		/**
		 * 計算済みであることを示すセルステータスです。
		 */
		CALCULATED
	}

	// セルのタイプを表す
	public enum CellType {
		/**
		 * セルが空であることを示します。セルの作成直後はこのタイプになっています。
		 */
		EMPTY,
		/**
		 * セルが計算式を持っていることを示します。
		 */
		FORMULA,
		/**
		 * セルが数値を持っていることを示します。
		 */
		NUMBER,
		/**
		 * セルが文字列を持っていることを示します。
		 */
		STRING,
		/**
		 * セルが論理値を持っていることを示します。
		 */
		BOOLEAN,
		/**
		 * セルが日付値を持っていることを示します。
		 */
		DATE
	}

	/**
	 * 式。式を持たないセルでは null
	 */
	protected Formula _formula;

	/**
	 * 今の値を計算したときに読まなかった参照の、式の中の番号(Formula.referencesAndDeleted() の順)。すべて読んだら null。<br>
	 * 参照の名前を書き換えても番号は変わらないので、そのまま使える
	 */
	private BitSet _unreadReferences;

	/**
	 * このセルのタイプ
	 */
	protected CellType _cellType = CellType.EMPTY;
	/**
	 * このセルの状態
	 */
	protected CellStatus _status = CellStatus.CALCULATED;

	/**
	 * このセルの値
	 */
	protected Value _value;

	/**
	 * セル名のパターン文字列
	 */

	protected static final String CELL_NAME_PATTERN = NamePatterns.CELL_NAME;

	/**
	 * セル名の正規表現パターン
	 */
	protected static Pattern _cellNamePattern = Pattern.compile(CELL_NAME_PATTERN);

	/**
	 * 完全修飾セル名のパターン文字列
	 */
	protected static final String FULLY_QUALIFIED_CELL_NAME_PATTERN = Sheet.SHEET_NAME_PATTERN + "!" + "[a-zA-Z_][a-zA-Z0-9_]*";

	/**
	 * 完全修飾セル名の正規表現パターン
	 */
	protected static Pattern _fullyQualifiedCellNamePattern = Pattern.compile(FULLY_QUALIFIED_CELL_NAME_PATTERN);

	/**
	 * 式を返します。返される文字列にはこの文字列が式であることを明示する"="が先頭に付けられます。<br>
	 * このセルが CellType.FORMULA でない場合、nullを返します。
	 *
	 * @return 式の文字列。セルが CellType.FORMULA でない場合、null
	 */
	public String getFormula() {

		if (_cellType == CellType.FORMULA) {
			return "=" + _formula.source();
		} else {
			return null;
		}
	}

	/**
	 * 式を返します
	 *
	 * @return 式。式を持たないセルでは null
	 */
	Formula formula() {
		return _formula;
	}

	/**
	 * このセルの名前を返します
	 *
	 * @return セルの名前
	 */
	public abstract String getName();

	/**
	 * このセルのラベルを返します
	 * @return セルのラベル
	 */
	public abstract String getLabel();
	/**
	 * このセルの完全修飾名を返します
	 * @return セルの完全修飾名
	 */
	public abstract String getFullyQualifiedName();

	/**
	 * このセルを持っているシートへの参照を返します
	 *
	 * @return このセルを持っているシートへの参照
	 */
	public abstract Sheet getSheet();

	/**
	 * このセルのステータスを返します
	 *
	 * @return このセルのステータス
	 */
	public CellStatus getStatus() {
		return _status;
	}

	/**
	 * このセルの値を文字列として返します
	 *
	 * @return セルの値の文字列表現
	 */
	public String getValueString() {
		return switch (_value) {
			case Value.Empty empty -> "";
			case Value.Bool(Boolean bool) -> bool.toString();
			case Value.DateTime(LocalDateTime dateTime) -> DateTimes.format(dateTime);
			// エラーの種類の名前を # と ! で囲む(DESIGN.md 3.11)
			case Value.Error error -> "#" + error.kind().name() + "!";
			case Value.Numeric(BigDecimal number) -> number.toString();
			case Value.Text(String text) -> text;
		};
	}

	/**
	 * このセルのタイプを返します
	 *
	 * @return このセルの、現在のタイプ
	 */
	public CellType getCellType() {
		return this._cellType;
	}

	/**
	 * セルの値を返します
	 *
	 * @return セルの値
	 */
	public Value getValue() {
		return _value;
	}

	/**
	 * セル名をセットします
	 *
	 * @param cellName 新しいセル名
	 * @throws IllegalArgumentException セル名として正しくない名前が渡された場合
	 */
	abstract void setName(String cellName);

	/**
	 * セル名をセットします
	 *
	 * @param cellName 新しいセル名
	 * @param createForTableCell テーブル用のセルを作成する場合true、そうでない場合falseを指定
	 * @throws IllegalArgumentException セル名として正しくない名前が渡された場合
	 */
	abstract void setName(String cellName, boolean createForTableCell) throws IllegalArgumentException;

	/**
	 * ラベルをセットします
	 * @param newLabel 新しいラベル
	 * @return このセルオブジェクトへの参照
	 */
	public abstract Cell setLabel(String newLabel);

	/**
	 * セルのステータスをセットします
	 *
	 * @param status
	 *            セルのステータス
	 */
	void setStatus(CellStatus status) {
		this._status = status;
	}

	/**
	 * セルの値をセットします
	 *
	 * @param value
	 *            セルの値
	 */
	void setValue(Value value) {
		this._value = value;
	}

	/**
	 * セルの値をセットします。<br>
	 * 渡された文字列から値の型を推測します(DESIGN.md 3.17)。次の順に調べます。
	 * <ol>
	 * <li><code>null</code> か空の文字列なら、空の値</li>
	 * <li>数値として読めれば、数値</li>
	 * <li><code>=</code> で始まれば、式</li>
	 * <li><code>TRUE</code>・<code>FALSE</code>(大文字と小文字は区別しない)なら、真偽値</li>
	 * <li>ISO 8601 の決まった形(DESIGN.md 3.12)なら、日時</li>
	 * <li>それ以外は、文字列</li>
	 * </ol>
	 * 型が分かっている値は、<code>setNumberValue</code> などの型ごとのメソッドで入れてください。
	 * @param value 値の文字列表現
	 * @return このセル
	 */
	public Cell setValue(String value) {

		if (value == null || value.equals("")) {
			setEmptyValue();
		} else if (isNumString(value)) {
			setNumberValue(new BigDecimal(value));
		} else if (isFormulaString(value)){
			setFormula(value);
		} else if (value.equalsIgnoreCase("TRUE")) {
			setBooleanValue(true);
		} else if (value.equalsIgnoreCase("FALSE")) {
			setBooleanValue(false);
		} else {
			// ISO 8601 の決まった形だけを日時として読む(DESIGN.md 3.12)
			Optional<LocalDateTime> dateTime = DateTimes.parse(value);
			if (dateTime.isPresent()) {
				setDateTimeValue(dateTime.get());
			} else {
				setTextValue(value);
			}
		}

		return this;
	}

	/**
	 * このセルが式を持っており、式の中に存在しないセルへの参照がある場合、対応するセルを作成します。
	 * セル参照に対応するセルがすでに存在する場合は何も行いません。<br>
	 * セル参照が他のシートへの参照だった場合、そのシートに対しセルを作成します。ただしシートが存在しない場合は
	 * ReferenceNotFoundExceptionが発生します。<br>
	 * このセルに式以外の値がセットされていた場合、何も行いません。
	 * @return cell このセル
	 */
	public Cell createUndefinedReferenceCells() {

		// cellのタイプが式でない場合、何もしない
		if (getCellType() != CellType.FORMULA) {
			return this;
		}

		Resolver resolver = getSheet().getBook().getResolver();
		for (Expr reference: _formula.references()) {
			// セル参照の場合
			if (reference instanceof Expr.Reference cellReference) {
				String refName = cellReference.reference();
				if (resolver.isFullyQualifiedName(refName)) {
					// セル参照が完全修飾セル名の場合、該当シートにセルを追加
					Sheet otherSheet = getSheet().getBook().getSheet(resolver.getSheetNameFromFullyQualifiedName(refName));
					otherSheet.addCell(refName);
				} else {
					// そうでない場合、このシートにセルを追加
					getSheet().addCell(refName);
				}
			}
		}

		// セルの状態を「計算必要」とし、セルの計算を行う
		this._status = CellStatus.REQUIRE_CALCULATION;
		getCalculator().calc(this);
		return this;
	}




	/**
	 * 文字列が数値を表す文字列かどうかを返します
	 * @param numString チェックする文字列
	 * @return 文字列が数値を表す場合true、そうでない場合false
	 */
	private boolean isNumString(String numString) {
		try {
			// 大きすぎる数値は、文字列として入れる
			return Limits.isAllowed(new BigDecimal(numString));
		} catch (NumberFormatException nfe) {
			return false;
		}
	}

	/**
	 * 文字列が式かどうかを返します
	 * @param formulaString チェックする文字列
	 * @return 文字列が式の場合true、そうでない場合false
	 */
	private boolean isFormulaString(String formulaString) {
		if (formulaString != null && formulaString.length() > 0 && formulaString.substring(0, 1).equals("=")) {
			return true;
		} else {
			return false;
		}
	}

	/**
	 * セルに数値をセットします。シートの <code>MathContext</code> の桁数に丸めて持ちます(DESIGN.md 3.17)。
	 *
	 * @param number セルの値
	 * @return このセルオブジェクトへの参照
	 * @throws NullPointerException <code>number</code> が <code>null</code> の場合
	 * @throws IllegalArgumentException 整数の部分か小数点以下が1万桁を超える場合(DESIGN.md 3.24)
	 */
	public Cell setNumberValue(BigDecimal number) {
		// セルを変える前に、値を作っておく
		Value value = new Value.Numeric(Limits.checkNumber(number.round(getSheet().getMathContext())));
		// セルのタイプを数値にセット
		this._cellType = CellType.NUMBER;
		// このセルが行っていたセル参照をすべて削除
		removeReferenceFromResolver();

		// 値をセット
		this._value = value;
		// 計算式関連のメンバをクリア(再計算が上限で止まっても残らないように、先に行う)
		this.clearForumlaMembers();

		// このセルを参照しているセルについて再計算が必要
		getCalculator().calc(this);

		return this;

	}

	/**
	 * セルに数値をセットします。<code>int</code> を渡したときも、このメソッドが呼ばれます。
	 *
	 * @param number セルの値
	 * @return このセルオブジェクトへの参照
	 */
	public Cell setNumberValue(long number) {
		return setNumberValue(BigDecimal.valueOf(number));
	}

	/**
	 * セルに数値をセットします。<br>
	 * <code>BigDecimal.valueOf(double)</code> で変換するので、<code>0.1</code> は <code>0.1</code> になります
	 * (<code>Double.toString</code> と同じ、一番短い10進数の形。DESIGN.md 3.17)。
	 *
	 * @param number セルの値
	 * @return このセルオブジェクトへの参照
	 * @throws IllegalArgumentException <code>NaN</code> か無限大の場合
	 */
	public Cell setNumberValue(double number) {
		if (Double.isNaN(number) || Double.isInfinite(number)) {
			throw new IllegalArgumentException("数値ではない値はセルに入れられません: " + number);
		}
		return setNumberValue(BigDecimal.valueOf(number));
	}

	/**
	 * セルに文字列をセットします。文字列から型を推測しません。
	 *
	 * @param string
	 *            セルの値
	 * @return このセルオブジェクトへの参照
	 */
	public Cell setTextValue(String string) {
		// セルのタイプを文字列にセット
		this._cellType = CellType.STRING;
		// このセルが行っていたセル参照をすべて削除
		removeReferenceFromResolver();

		// 値をセット
		this._value = new Value.Text(string);

		// 計算式関連のメンバをクリア(再計算が上限で止まっても残らないように、先に行う)
		this.clearForumlaMembers();

		// このセルを参照しているセルについて再計算が必要
		getCalculator().calc(this);

		return this;

	}

	/**
	 * セルに論理値をセットします
	 * @param bool セルの値
	 * @return このセルオブジェクトへの参照
	 */
	public Cell setBooleanValue(boolean bool) {
		// セルのタイプを論理型にセット
		this._cellType = CellType.BOOLEAN;
		// このセルが行っていたセル参照をすべて削除
		removeReferenceFromResolver();

		// 値をセット
		this._value = new Value.Bool(bool);

		// 計算式関連のメンバをクリア(再計算が上限で止まっても残らないように、先に行う)
		this.clearForumlaMembers();

		// このセルを参照しているセルについて再計算が必要
		getCalculator().calc(this);

		return this;
	}

	/**
	 * セルに日付をセットします。0時の日時として持ちます(DESIGN.md 3.12)。
	 * @param date セルの値
	 * @return このセルオブジェクトへの参照
	 * @throws IllegalArgumentException 0000年から9999年の範囲の外の場合
	 */
	public Cell setDateValue(LocalDate date) {
		return setDateTimeValue(date.atStartOfDay());
	}

	/**
	 * セルに日時をセットします。ミリ秒より細かい部分は切り捨てます(DESIGN.md 3.12)。
	 * @param dateTime セルの値
	 * @return このセルオブジェクトへの参照
	 * @throws IllegalArgumentException 0000年から9999年の範囲の外の場合
	 */
	public Cell setDateTimeValue(LocalDateTime dateTime) {
		// 範囲の外なら、セルを変える前に例外にする
		Value value = new Value.DateTime(dateTime.truncatedTo(ChronoUnit.MILLIS));
		// セルのタイプを日付型にセット
		this._cellType = CellType.DATE;
		// このセルが行っていたセル参照をすべて削除
		removeReferenceFromResolver();

		// 値をセット
		this._value = value;

		// 計算式関連のメンバをクリア(再計算が上限で止まっても残らないように、先に行う)
		this.clearForumlaMembers();

		// このセルを参照しているセルについて再計算が必要
		getCalculator().calc(this);

		return this;
	}

	/**
	 * セルに式をセットします。 式が入力されると、このセルは再計算が必要な状態となります。
	 *
	 * @param formula
	 *            式
	 * @return このセルオブジェクトへの参照
	 */
	public Cell setFormula(String formula) {
		// 式の先頭に"="が付いている場合、これを取り除く
		if (formula != null && formula.length() > 0 && formula.substring(0, 1).equals("=")) {
			formula = formula.substring(1);
		}

		// 式を解析して格納する
		putFormula(FormulaParser.makeFormula(formula, this instanceof TableCell));
		getCalculator().calc(this);
		return this;
	}

	/**
	 * 解析した式を入れ、式の中の参照を登録します。再計算はしません。
	 * @param formula 解析した式
	 */
	void putFormula(Formula formula) {
		// セルのタイプを式にセット
		this._cellType = CellType.FORMULA;
		// このセルが行っていたセル参照をすべて削除
		removeReferenceFromResolver();
		this._formula = formula;
		if (this._formula instanceof Formula.Invalid invalid) {
			// 解析できなかった場合、解析で分かった位置と理由を持つエラーにする(DESIGN.md 3.14)
			this._status = CellStatus.CALCULATED;
			this._value = new Value.Error(Value.ErrorKind.INVALID_FORMULA, getFullyQualifiedName(), invalid.message(),
					invalid.position());
			return;
		}

		// 式の中に参照が含まれる場合、参照していることを登録する
		registerReferences();

		this._status = CellStatus.REQUIRE_CALCULATION;
	}

	/**
	 * このセルの式の中の参照を登録します。式がなければ何もしません。<br>
	 * 参照しているテーブルのセルが増えたときは、もう一度呼ぶと、増えたセルへの参照も登録されます。
	 */
	void registerReferences() {
		if (this._formula == null) {
			return;
		}
		Resolver resolver = getSheet().getBook().getResolver();
		for (Expr reference : this._formula.references()) {
			switch (reference) {
			case Expr.Reference cellReference -> resolver.registReferences(this, cellReference.reference());
			case Expr.GroupReference groupReference -> resolver.registGroupReferences(this, groupReference.groupReference());
			case Expr.TableReference tableReference -> resolver.registTableReferences(this, tableReference.tableReference());
			default -> throw new AssertionError("Not a reference: " + reference);
			}
		}
	}

	/**
	 * このセルの値を空にします
	 * @return このセルオブジェクトへの参照
	 */
	public Cell setEmptyValue() {
		// セルのタイプを空にセット
		this._cellType = CellType.EMPTY;
		// このセルが行っていたセル参照をすべて削除
		removeReferenceFromResolver();

		// 値をセット
		this._value = EMPTY_VALUE;

		// 計算式関連のメンバをクリア(再計算が上限で止まっても残らないように、先に行う)
		this.clearForumlaMembers();

		// このセルを参照しているセルについて再計算が必要
		getCalculator().calc(this);

		return this;
	}

	/**
	 * 式を持たないセルに、確かめ終わった値を入れます。再計算はしません(DESIGN.md 3.19)。
	 * @param value 入れる値。エラー以外
	 */
	void putValue(Value value) {
		this._cellType = switch (value) {
			case Value.Empty empty -> CellType.EMPTY;
			case Value.Numeric numeric -> CellType.NUMBER;
			case Value.Text text -> CellType.STRING;
			case Value.Bool bool -> CellType.BOOLEAN;
			case Value.DateTime dateTime -> CellType.DATE;
			case Value.Error error -> throw new AssertionError("Not a value to set: " + error);
		};
		this._value = value;
	}

	/**
	 * このセルの式の中の参照(グループとテーブルの参照も含む)の登録を、すべて取り消します。<br>
	 */
	void removeReferenceFromResolver() {
		getSheet().getBook().getResolver().removeReferences(this);
	}

	/**
	 * 参照先の名前やグループの中身が変わったときに、参照を登録し直します。
	 */
	void renewReferences() {
		removeReferenceFromResolver();
		registerReferences();
	}

	/**
	 * 式の中の参照を書き換えます。参照のほかの部分は、書かれたとおりに残します。解析できない式は書き換えません。<br>
	 * 参照の登録と再計算はしません(DESIGN.md 3.21、3.22)。
	 * @param rewriter 式の中に書かれた参照を受け取り、新しい書き方を返す処理。変えないなら、渡されたものを返す
	 */
	void rewriteReferences(UnaryOperator<String> rewriter) {
		if (this._formula == null) {
			return;
		}
		String source = this._formula.source();
		StringBuilder newSource = new StringBuilder();
		int copied = 0;
		for (Expr reference : this._formula.references()) {
			String name = Formula.nameOf(reference);
			String newName = rewriter.apply(name);
			if (!name.equals(newName)) {
				newSource.append(source, copied, reference.position()).append(newName);
				copied = reference.position() + name.length();
			}
		}
		if (copied > 0) {
			this._formula = FormulaParser.makeRewrittenFormula(newSource.append(source, copied, source.length()).toString());
		}
	}

	/**
	 * 解析できない式のエラーが持つ元のセルの名前を、今の名前にします。<br>
	 * 解析できない式は再計算されないので、セルの名前が変わったときに呼びます。
	 */
	void renewErrorOrigin() {
		if (this._formula instanceof Formula.Invalid && this._value instanceof Value.Error error) {
			this._value = new Value.Error(error.kind(), getFullyQualifiedName(), error.message(), error.position());
		}
	}

	/**
	 * 渡された文字列がセル名として正しいかチェックします。
	 * @param cellName チェックするセル名
	 * @return セル名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidCellName(String cellName) {
		return _cellNamePattern.matcher(cellName).matches();
	}

	/**
	 * 渡された文字列が完全修飾セル名として正しいかチェックします。
	 * @param cellName チェックするセル名
	 * @return セル名として正しい場合true、そうでない場合false
	 */
	public static boolean isValidFullyQualifiedCellName(String fullyQualifiedCellName) {
		return _fullyQualifiedCellNamePattern.matcher(fullyQualifiedCellName).matches();
	}
	
	/**
	 * 計算機オブジェクトを返します
	 * @return 計算機オブジェクト
	 */
	private Calculator getCalculator() {
		return getSheet().getBook().getCalculator();
	}

	/**
	 * 計算する中で読んだ参照を記録します(DESIGN.md 3.26)。
	 * @param read 読んだ参照。式の木の節を、同じオブジェクトかどうかで区別する集合
	 */
	void recordRead(Set<Expr> read) {
		List<Expr> references = this._formula.referencesAndDeleted();
		BitSet unread = null;
		if (read.size() < references.size()) {
			unread = new BitSet(references.size());
			for (int i = 0; i < references.size(); i++) {
				if (!read.contains(references.get(i))) {
					unread.set(i);
				}
			}
		}
		this._unreadReferences = unread;
	}

	/**
	 * このセルの式に書かれた参照を、書かれた順に返します(DESIGN.md 3.26)。<br>
	 * 値がどのセルから計算されたかを調べるときに使います。直接の参照だけを返すので、元の入力までたどるときは、
	 * 参照先のセルでも繰り返し呼びます。循環参照があるので、一度調べたセルは飛ばしてください。<br>
	 * 範囲とグループは1つの参照にまとめ、中のセルは<code>Reference.cells()</code>に入れます。
	 * 同じ参照が何度も書かれていれば、その回数だけ返します。<br>
	 * 再計算を止めている間は、<code>Reference.used()</code>は計算し直す前の値のものです。
	 * @return 参照のリスト(変更できない)。式のないセルと、解析できなかった式のセルでは空
	 */
	public List<Reference> getReferences() {
		if (this._formula == null) {
			return List.of();
		}
		List<Reference> result = new ArrayList<>();
		for (Expr expr : this._formula.referencesAndDeleted()) {
			boolean used = this._status == CellStatus.CALCULATED
					&& (this._unreadReferences == null || !this._unreadReferences.get(result.size()));
			result.add(toReference(expr, used));
		}
		return List.copyOf(result);
	}

	private Reference toReference(Expr expr, boolean used) {
		if (expr instanceof Expr.Literal) {
			return new Reference(Reference.Kind.DELETED, FormulaParser.BROKEN_REFERENCE, expr.position(), null, false, used,
					List.of());
		}
		Resolver resolver = getSheet().getBook().getResolver();
		String text = Formula.nameOf(expr);
		String target = resolver.getReferenceName(this, text);
		Reference.Kind kind = switch (expr) {
			case Expr.GroupReference group -> Reference.Kind.GROUP;
			case Expr.TableReference table -> Reference.Kind.TABLE;
			default -> Reference.Kind.CELL;
		};
		Collection<Cell> cells;
		try {
			cells = switch (kind) {
				case GROUP -> resolver.getCellsFromGroup(target);
				case TABLE -> resolver.getCellsFromTable(target);
				default -> List.of(resolver.getCell(target));
			};
		} catch (ReferenceNotFoundException | IllegalArgumentException e) {
			// 行番号・列番号が0や範囲の外のときは IllegalArgumentException になる
			return new Reference(kind, text, expr.position(), target, false, used, List.of());
		}
		return new Reference(kind, text, expr.position(), target, true, used, List.copyOf(cells));
	}

	/**
	 * このセルの、式関連のメンバを初期化します。
	 */
	private void clearForumlaMembers() {
		this._formula = null;
		this._unreadReferences = null;
	}

	/* (非 Javadoc)
	 * @see java.lang.Object#toString()
	 */
	@Override
	public String toString() {
		return getName() + "=" + _value.toString();
	}

	/* (非 Javadoc)
	 * @see java.lang.Comparable#compareTo(java.lang.Object)
	 */
	public int compareTo(Cell o) {
		return (this.getFullyQualifiedName().compareTo(o.getFullyQualifiedName()));
	}

}
