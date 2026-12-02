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
package com.nissy_ki_chi.picosheet.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.nissy_ki_chi.picosheet.core.Cell.CellStatus;
import com.nissy_ki_chi.picosheet.core.Cell.CellType;
import com.nissy_ki_chi.picosheet.core.Value.ErrorKind;



class Calculator {

	/**
	 * このオブジェクトを持っているBookオブジェクトへの参照
	 */
	private Book _book;
	/**
	 * 自動再計算の有効無効を示すフラグ
	 */
	private boolean _recalcEnabled;

	/**
	 * このオブジェクトを所有するBookオブジェクトを指定して、このオブジェクトを初期化します。
	 * @param _book このオブジェクトを所有するBookオブジェクト
	 */
	public Calculator (Book book) {
		this._book = book;
		this._recalcEnabled = true;
	}


	/**
	 * 指定したCellオブジェクトを計算します。<br>
	 * このオブジェクトを参照しているセルがある場合、それらのセルも再計算されます。<br>
	 * <br>
	 * このメソッドを呼び出すセルは、事前に書き込みロックを取得していなければなりません。
	 * @param cellname 計算キューに追加するセル名 ブック名からセル名までを含んだFull Qualified Cell Nameで表します
	 * @throws ReferenceNotFoundException
	 */
	void calc(String cellname) throws ReferenceNotFoundException {

		calc(this._book.getResolver().getCell(cellname));

	}

	/**
	 * 指定したCellオブジェクトを計算します。<br>
	 * このオブジェクトを参照しているセルがある場合、それらのセルも再計算されます。<br>
	 * <br>
	 * このメソッドを呼び出すセルは、事前に書き込みロックを取得していなければなりません。
	 * @param cell 計算キューに追加するCellオブジェクト
	 */
	void calc(Cell cell) {

		// 再計算が許可されていれば即時に再計算する
		if (this._recalcEnabled) {
			doCalc(cell);
			recalcReferencingCells(cell);
		}

	}


	/**
	 * 渡されたSetに含まれるすべてのCellオブジェクトに対して計算を行います。<br>
	 * このメソッドを呼び出すセルは、事前に書き込みロックを取得していなければなりません。
	 * @param cells 計算キューに追加するCellオブジェクトを含むSet
	 */
	void calc(Set<Cell> cells)   {
		for (Cell cell : cells) {
			calc(cell);
		}
	}

	/**
	 * 再計算を許可します。
	 */
	void recalcEnable() {

		this._recalcEnabled = true;

		// 全シートのすべてのセルを計算対象にする
		List<Cell> recalcCells = new ArrayList<Cell>();
		for (Sheet sheet: this._book.getSheets()) {
			for (Cell cell: sheet.getCells()) {
				if (cell.getCellType().equals(Cell.CellType.FORMULA)) {
					// セルのタイプが式であっても、解析できなかった式のセルは対象外
					if (cell.formula() instanceof Formula.Invalid) {
						continue;
					} else {
						cell.setStatus(Cell.CellStatus.REQUIRE_CALCULATION);
						recalcCells.add(cell);
					}
				}
			}
		}
		// 計算対象のセルを計算する
		for (Cell cell: recalcCells) {
			doCalc(cell);
		}
	}

	/**
	 * 再計算を禁止します。
	 */
	void recalcDisable() {
		// 再計算を禁止する
		this._recalcEnabled = false;
	}

	/**
	 * 再計算が有効かどうかを返します。
	 * @return 再計算が有効の場合true、そうでない場合false
	 */
	boolean isRecalcEnable() {
		return _recalcEnabled;
	}

	/**
	 * 引数に渡されたセルを参照しているセルを再計算します<br>
	 * Cellオブジェクトのコレクションを引数に取る同名のメソッドと異なり、
	 * 引数に渡されたセルを参照しているセルを再帰的に調査し、すべて再計算します。
	 * @param cell 再計算対象のセル
	 */
	void recalcReferencingCells(Cell cell) {

		// このセルを参照しているセルがある場合、それらも再計算が必要
		// このセルを参照しているすべてのセル(=再計算が必要なセル)を取得して再計算する
		Resolver resolver = this._book.getResolver();
		Set<Cell> recalcCells = resolver.getReferencingCells(cell);
		recalcReferencingCells(recalcCells);
	}

	/**
	 * コレクションに含まれるセルを再計算します。<br>
	 * @param recalcCells 再計算対象のセル
	 */
	void recalcReferencingCells(Collection<Cell> recalcCells) {
		// 再計算対象となったセルを「計算必要」ステータスにする
		for (Cell refCell : recalcCells) {
			refCell.setStatus(CellStatus.REQUIRE_CALCULATION);
		}
		// 再計算対象となったセルを計算する
		for (Cell refCell : recalcCells) {
			doCalc(refCell);
		}

	}


	/**
	 * 渡されたセルを計算します。<br>
	 * 式の計算は Evaluator が行います。参照先のセルが「計算必要」なら、参照から値を得る口の中で先に計算します。
	 * 計算した結果がエラーなら、セルの状態をエラーにします。
	 * @param cell セルオブジェクト
	 */
	private void doCalc(Cell cell) {

		// セルのタイプが式でなければ何もしない
		if (cell.getCellType() != CellType.FORMULA) {
			return;
		}
		// セルのタイプが式であっても、ステータスが「計算必要」でなければ何もしない
		if (cell.getStatus() != CellStatus.REQUIRE_CALCULATION) {
			return;
		}
		// 解析できなかった式は計算しない(値は式を設定したときにエラーにしてある)
		if (!(cell.formula() instanceof Formula.Parsed parsed)) {
			return;
		}

		// セルの状態を計算中にする
		cell.setStatus(CellStatus.UNDER_CALCULATION);

		Evaluator evaluator = new Evaluator(cell.getSheet().getMathContext(), new CellLookup(cell), _book.getFunctions());
		Value result = evaluator.evaluate(parsed.expr());

		cell.setValue(ElementValues.toElement(result));
		cell.setStatus(result instanceof Value.Error ? CellStatus.ERROR : CellStatus.CALCULATED);
	}

	/**
	 * 参照先のセルが計算必要の場合、計算します。計算中の場合は循環参照しているので、循環参照のエラーにします。
	 * @param cell 参照先のセル
	 */
	private void recalcIfRequired(Cell cell) {
		// 参照するセルのステータスが計算中の場合、循環参照している
		if (cell.getStatus() == CellStatus.UNDER_CALCULATION) {
			// 循環参照エラーの値をセットする
			cell.setValue(ElementValues.toElement(CIRCULAR_REFERENCE));
			cell.setStatus(CellStatus.ERROR);
		}

		// 参照するセルのステータスが計算必要の場合、計算を行う
		if (cell.getStatus() == CellStatus.REQUIRE_CALCULATION) {
			doCalc(cell);
		}
	}

	private static final Value.Error INVALID_REFERENCE = new Value.Error(ErrorKind.INVALID_REFERENCE);
	private static final Value.Error CIRCULAR_REFERENCE = new Value.Error(ErrorKind.CIRCULAR_REFERENCE);

	/**
	 * 計算しているセルから見た、参照から値を得る口です(DESIGN.md 3.8)。<br>
	 * 参照先のセルが計算必要なら、先に計算します(再帰)。Kahn のアルゴリズムで順番を決める再計算は、次の段階で作ります。
	 */
	private final class CellLookup implements Evaluator.ReferenceLookup {

		/**
		 * 計算しているセル
		 */
		private final Cell _cell;

		CellLookup(Cell cell) {
			this._cell = cell;
		}

		@Override
		public Value valueOf(Expr.Reference reference) {
			Cell referCell = findCell(reference.reference());
			if (referCell == null) {
				return INVALID_REFERENCE;
			}
			return valueOf(referCell);
		}

		@Override
		public Argument areaOf(Expr.TableReference table) {
			Range range;
			try {
				range = _book.getResolver().getRangeFromTable(qualify(table.tableReference()));
			} catch (ReferenceNotFoundException | IllegalArgumentException e) {
				return new Argument.Single(INVALID_REFERENCE);
			}
			List<Value> values = new ArrayList<>(range.getRowSize() * range.getColSize());
			// Range.getCells() は行ごとの順(左から右、上から下)
			for (Cell cell : range.getCells()) {
				values.add(valueOf(cell));
			}
			return new ValueArea(range.getRowSize(), range.getColSize(), values);
		}

		@Override
		public Argument bagOf(Expr.GroupReference group) {
			Collection<Cell> cells;
			try {
				cells = _book.getResolver().getCellsFromGroup(qualify(group.groupReference()));
			} catch (ReferenceNotFoundException e) {
				return new Argument.Single(INVALID_REFERENCE);
			}
			List<Value> values = new ArrayList<>(cells.size());
			for (Cell cell : cells) {
				values.add(valueOf(cell));
			}
			return new ValueBag(values);
		}

		/**
		 * 参照先のセルを、必要なら計算してから、その値を返します。
		 */
		private Value valueOf(Cell referCell) {
			recalcIfRequired(referCell);
			return ElementValues.toValue(referCell.getValue());
		}

		/**
		 * シート名の付いていない範囲の名前に、計算しているセルのシート名を付けます。
		 */
		private String qualify(String name) {
			return name.contains("!") ? name : _cell.getSheet().getName() + "!" + name;
		}

		/**
		 * 参照しているセルを探します。見つからなければ null を返します。<br>
		 * テーブルの中のセルの式では、セルのアドレス(A1 など)はそのテーブルのセルを指します。
		 */
		private Cell findCell(String name) {
			Table defaultTable = (_cell instanceof TableCell tableCell) ? tableCell.getTable() : null;
			String referenceCellName;
			if (defaultTable == null &&
					!Cell.isValidFullyQualifiedCellName(name) &&
					!Table.isValidFullyQualifiedTableNameWithAddress(name)) {
				referenceCellName = _cell.getSheet().getName() + "!" + name;
			} else {
				referenceCellName = name;
			}
			try {
				return _book.getResolver().getCell(referenceCellName, defaultTable);
			} catch (ReferenceNotFoundException e) {
				return null;
			}
		}
	}

}
