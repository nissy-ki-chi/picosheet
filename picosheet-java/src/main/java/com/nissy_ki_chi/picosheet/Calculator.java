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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.nissy_ki_chi.picosheet.Cell.CellStatus;
import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;

import com.nissy_ki_chi.picosheet.internal.Evaluator;
import com.nissy_ki_chi.picosheet.internal.Expr;
import com.nissy_ki_chi.picosheet.internal.Formula;
import com.nissy_ki_chi.picosheet.internal.ValueArea;
import com.nissy_ki_chi.picosheet.internal.ValueBag;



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
	 * NotYetCalculated で計算をやり直した回数(テスト用)
	 */
	private long _retryCount;

	/**
	 * 今の再計算で読んだセルの延べ数(DESIGN.md 3.28)
	 */
	private long _cellReads;
	/**
	 * 今の再計算で、式の結果になった文字列の長さの合計
	 */
	private long _textLength;

	/**
	 * 実行中の completing() の数
	 */
	private int _completing = 0;
	/**
	 * completing() の中で上限を超えたことを知らせる例外。終わりに投げる。なければ null
	 */
	private LimitExceededException _deferred;

	/**
	 * 文字列の長さに加えない、短いエラーの説明の長さ
	 */
	private static final int UNCOUNTED_MESSAGE_LENGTH = 100;

	/**
	 * 循環参照の説明に名前を書くセルの数の上限
	 */
	private static final int MAX_LOOP_CELLS_IN_MESSAGE = 10;

	/**
	 * この桁数までの数値は、文字列の長さの合計に加えない
	 */
	private static final int UNCOUNTED_DIGITS = 100;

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
			recalculate(List.of(cell));
		}

	}


	/**
	 * 渡されたSetに含まれるすべてのCellオブジェクトに対して計算を行います。<br>
	 * このメソッドを呼び出すセルは、事前に書き込みロックを取得していなければなりません。
	 * @param cells 計算キューに追加するCellオブジェクトを含むSet
	 */
	void calc(Set<Cell> cells)   {
		if (this._recalcEnabled) {
			recalculate(cells);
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
			// テーブルの中のセルも含める
			for (Cell cell: sheet.allCells()) {
				// 解析できなかった式のセルは対象外
				if (isCalculable(cell)) {
					cell.setStatus(Cell.CellStatus.REQUIRE_CALCULATION);
					recalcCells.add(cell);
				}
			}
		}
		// 計算対象のセルを計算する
		recalculate(recalcCells);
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
		calc(cell);
	}

	/**
	 * コレクションに含まれるセルを再計算します。<br>
	 * @param recalcCells 再計算対象のセル
	 */
	void recalcReferencingCells(Collection<Cell> recalcCells) {
		// 再計算対象となったセルを「計算必要」ステータスにする
		for (Cell refCell : recalcCells) {
			if (isCalculable(refCell)) {
				refCell.setStatus(CellStatus.REQUIRE_CALCULATION);
			}
		}
		// 再計算が許可されていれば、再計算対象となったセルを計算する
		if (this._recalcEnabled) {
			recalculate(recalcCells);
		}

	}


	/**
	 * NotYetCalculated で計算をやり直した回数を返します。循環のないブックでは増えません(テスト用)。
	 * @return 計算をやり直した回数
	 */
	long retryCount() {
		return _retryCount;
	}

	/**
	 * 計算できるセル(解析できた式を持つセル)かどうかを返します。
	 */
	private static boolean isCalculable(Cell cell) {
		return cell.getCellType() == CellType.FORMULA && cell.formula() instanceof Formula.Parsed;
	}

	/**
	 * 渡されたセルと、それらを参照しているセルを再計算します(DESIGN.md 3.8)。<br>
	 * 渡されたセルのうち計算できて「計算必要」のものと、渡されたセルから参照の表をたどって見つかった計算できるセルを、
	 * Kahn のアルゴリズムで決めた順に、自分で持つスタックを使って計算します。セルの間では再帰を使いません。
	 * @param changedCells 値や式を変えたセル
	 */
	private void recalculate(Collection<Cell> changedCells) {
		Resolver resolver = _book.getResolver();

		// 1. 集める：参照の表を幅優先探索でたどり、「計算必要」のセルを集める
		Set<Cell> targets = new LinkedHashSet<>();
		Set<Cell> visited = new HashSet<>();
		// グループと範囲は1つの中継点として扱い、中のセルの数だけたどり直さない(DESIGN.md 3.27)
		Set<Referrers> expanded = Resolver.newReferrersSet();
		Deque<Cell> queue = new ArrayDeque<>();
		for (Cell cell : changedCells) {
			if (isCalculable(cell) && cell.getStatus() == CellStatus.REQUIRE_CALCULATION) {
				targets.add(cell);
			}
			if (visited.add(cell)) {
				queue.add(cell);
			}
		}
		while (!queue.isEmpty()) {
			for (Cell referencing : resolver.getDirectReferencingCells(queue.poll(), expanded)) {
				// 式を持たないセルは、値が変わらないので先をたどらない
				if (!isCalculable(referencing)) {
					continue;
				}
				if (targets.add(referencing)) {
					referencing.setStatus(CellStatus.REQUIRE_CALCULATION);
				}
				if (visited.add(referencing)) {
					queue.add(referencing);
				}
			}
		}

		// 2. 数える：集めたセルの中にある参照先の数。グループと範囲は、集めたセルを含むものを参照先1つと数える
		Map<Cell, Integer> inDegree = new HashMap<>();
		Map<Referrers, Integer> areaInDegree = new IdentityHashMap<>();
		for (Cell cell : targets) {
			inDegree.putIfAbsent(cell, 0);
			for (Cell referencing : resolver.getSingleReferencingCells(cell)) {
				if (targets.contains(referencing)) {
					inDegree.merge(referencing, 1, Integer::sum);
				}
			}
			for (Referrers area : resolver.getReferencingAreas(cell)) {
				if (areaInDegree.merge(area, 1, Integer::sum) == 1) {
					for (Cell referencing : area.cells()) {
						if (targets.contains(referencing)) {
							inDegree.merge(referencing, 1, Integer::sum);
						}
					}
				}
			}
		}

		// 3. 並べる：Kahn のアルゴリズム。順番に入らなかったセルは残り
		List<Cell> order = new ArrayList<>(targets.size());
		Deque<Cell> ready = new ArrayDeque<>();
		for (Cell cell : targets) {
			if (inDegree.get(cell) == 0) {
				ready.add(cell);
			}
		}
		while (!ready.isEmpty()) {
			Cell cell = ready.poll();
			order.add(cell);
			for (Cell referencing : resolver.getSingleReferencingCells(cell)) {
				if (targets.contains(referencing) && inDegree.merge(referencing, -1, Integer::sum) == 0) {
					ready.add(referencing);
				}
			}
			for (Referrers area : resolver.getReferencingAreas(cell)) {
				// グループや範囲の中のセルがすべて並んだら、それを参照しているセルに進む
				if (areaInDegree.merge(area, -1, Integer::sum) == 0) {
					for (Cell referencing : area.cells()) {
						if (targets.contains(referencing) && inDegree.merge(referencing, -1, Integer::sum) == 0) {
							ready.add(referencing);
						}
					}
				}
			}
		}

		// 4. 積む：残りを下に、その上に Kahn の順が上から出てくるように積む
		Deque<Cell> stack = new ArrayDeque<>();
		Set<Cell> ordered = new HashSet<>(order);
		for (Cell cell : targets) {
			if (!ordered.contains(cell)) {
				stack.push(cell);
			}
		}
		for (int i = order.size() - 1; i >= 0; i--) {
			stack.push(order.get(i));
		}

		// 5. 計算する
		calculate(stack);
	}

	/**
	 * スタックに積んだセルを、上から計算します。<br>
	 * 参照先が「計算必要」なら、参照先を積んで先に計算し、そのあとでこのセルを最初から計算し直します。
	 * 参照先が「計算中」なら、スタックのその参照先から上の計算中のセルが循環しているので、循環参照のエラーにします。
	 * @param stack 計算するセルのスタック
	 */
	private void calculate(Deque<Cell> stack) {
		if (_deferred != null) {
			// もう止めることが決まっている。「計算必要」の印だけを付けておく
			return;
		}
		_cellReads = 0;
		_textLength = 0;
		try {
			calculateAll(stack);
		} catch (LimitExceededException e) {
			// 途中で止めたセルも、まだ計算していないことにする
			for (Cell cell : stack) {
				if (cell.getStatus() == CellStatus.UNDER_CALCULATION) {
					cell.setStatus(CellStatus.REQUIRE_CALCULATION);
				}
			}
			if (_completing > 0) {
				_deferred = e;
				return;
			}
			throw e;
		}
	}

	/**
	 * 途中で何度か再計算する変更を、最後まで行います。<br>
	 * 途中の再計算が上限を超えても、変更を終えてから例外を投げるので、グループに消したセルが残るようなことがありません(DESIGN.md 3.28)。
	 * @param change セルやグループの変更
	 */
	void completing(Runnable change) {
		LimitExceededException deferred = null;
		_completing++;
		try {
			change.run();
		} finally {
			_completing--;
			if (_completing == 0) {
				deferred = _deferred;
				_deferred = null;
			}
		}
		if (deferred != null) {
			throw deferred;
		}
	}

	private void calculateAll(Deque<Cell> stack) {
		while (!stack.isEmpty()) {
			Cell cell = stack.peek();
			if (cell.getStatus() != CellStatus.REQUIRE_CALCULATION && cell.getStatus() != CellStatus.UNDER_CALCULATION) {
				// もう計算済み
				stack.pop();
				continue;
			}
			cell.setStatus(CellStatus.UNDER_CALCULATION);
			CellLookup lookup = new CellLookup(cell);
			try {
				Formula.Parsed parsed = (Formula.Parsed) cell.formula();
				Evaluator evaluator = new Evaluator(cell.getSheet().getMathContext(), lookup, _book.getFunctions().table());
				Value result = evaluator.evaluate(parsed.expr());
				countText(result);
				// このセルで起きたエラーに、元のセルとしてこのセルの名前を入れる(DESIGN.md 3.14)
				if (result instanceof Value.Error error && error.origin() == null) {
					result = new Value.Error(error.kind(), cell.getFullyQualifiedName(), error.message(), error.position());
				}
				cell.setValue(result);
				cell.setStatus(CellStatus.CALCULATED);
				cell.recordRead(lookup._read);
				stack.pop();
			} catch (NotYetCalculated e) {
				// 先に参照先を計算する。cell は計算中のまま待つ
				_retryCount++;
				// このあと循環参照のエラーになると計算し直さないので、ここまでに読んだ参照を記録する
				cell.recordRead(lookup._read);
				for (Cell pending : e.cells) {
					stack.push(pending);
				}
			} catch (CircularReferenceFound e) {
				cell.recordRead(lookup._read);
				// スタックの e.cell から上の計算中のセルが循環している。循環参照のエラーにする
				// それぞれのセルが、自分を元のセルとするエラーになる(DESIGN.md 3.14)
				// (エラーにしたセルは、上に出てきたときに計算済みとして取り除かれる)
				List<Cell> loop = new ArrayList<>();
				for (Cell stacked : stack) {
					if (stacked.getStatus() == CellStatus.UNDER_CALCULATION) {
						loop.add(stacked);
					}
					if (stacked == e.cell) {
						break;
					}
				}
				// スタックは上から(あとで積んだ、参照される側から)回るので、参照する向きに並べ直す
				Collections.reverse(loop);
				// 長い循環では、すべてのセルの説明にすべての名前を書くと、セルの数の2乗の大きさになる
				int omitted = loop.size() - MAX_LOOP_CELLS_IN_MESSAGE;
				String message = "Circular reference: " + loop.stream().limit(MAX_LOOP_CELLS_IN_MESSAGE)
						.map(Cell::getFullyQualifiedName).collect(Collectors.joining(" -> "))
						+ (omitted > 0 ? " -> ... (" + omitted + " more)" : "")
						+ " -> " + loop.get(0).getFullyQualifiedName();
				for (Cell looped : loop) {
					looped.setValue(new Value.Error(ErrorKind.CIRCULAR_REFERENCE, looped.getFullyQualifiedName(), message, -1));
					looped.setStatus(CellStatus.CALCULATED);
				}
			}
		}
	}

	/**
	 * 読むセルの数を加え、上限を超えるなら再計算を止めます。
	 */
	private void countReads(long cells) {
		_cellReads += cells;
		if (_cellReads > _book.getLimits().maxCellReads()) {
			throw new LimitExceededException(LimitExceededException.Kind.CELL_READS, _book.getLimits().maxCellReads());
		}
	}

	/**
	 * 式の結果の文字列の長さを加え、上限を超えるなら再計算を止めます。桁数の多い数値と長いエラーの説明も、文字列と同じくらいメモリを使うので加えます。
	 */
	private void countText(Value result) {
		if (result instanceof Value.Text text) {
			_textLength += text.value().length();
		} else if (result instanceof Value.Numeric numeric && numeric.value().precision() > UNCOUNTED_DIGITS) {
			_textLength += numeric.value().precision();
		} else if (result instanceof Value.Error error && error.message().length() > UNCOUNTED_MESSAGE_LENGTH) {
			_textLength += error.message().length();
		} else {
			return;
		}
		if (_textLength > _book.getLimits().maxTextLength()) {
			throw new LimitExceededException(LimitExceededException.Kind.TEXT_LENGTH, _book.getLimits().maxTextLength());
		}
	}

	/**
	 * 参照先のセルがまだ計算されていないことを知らせる例外です。パッケージの外には出しません。
	 */
	private static final class NotYetCalculated extends RuntimeException {
		private static final long serialVersionUID = 1L;
		/**
		 * 先に計算するセル
		 */
		final transient List<Cell> cells;

		NotYetCalculated(List<Cell> cells) {
			super(null, null, false, false);
			this.cells = cells;
		}
	}

	/**
	 * 計算中のセルを参照した(循環している)ことを知らせる例外です。パッケージの外には出しません。
	 */
	private static final class CircularReferenceFound extends RuntimeException {
		private static final long serialVersionUID = 1L;
		/**
		 * 参照した計算中のセル
		 */
		final transient Cell cell;

		CircularReferenceFound(Cell cell) {
			super(null, null, false, false);
			this.cell = cell;
		}
	}

	private static Value.Error referenceNotFound(String name) {
		return new Value.Error(ErrorKind.INVALID_REFERENCE, "Reference not found: " + name);
	}

	/**
	 * 計算しているセルから見た、参照から値を得る口です(DESIGN.md 3.8)。<br>
	 * 参照先のセルが「計算必要」なら NotYetCalculated を、「計算中」なら CircularReferenceFound を投げます。
	 * 範囲の中に計算していないセルが複数あれば、まとめて知らせます。
	 */
	private final class CellLookup implements Evaluator.ReferenceLookup {

		/**
		 * 計算しているセル
		 */
		private final Cell _cell;
		/**
		 * 計算する中で読んだ参照(DESIGN.md 3.26)。式の木の節を、同じオブジェクトかどうかで区別する
		 */
		private final Set<Expr> _read = Collections.newSetFromMap(new IdentityHashMap<>(4));

		CellLookup(Cell cell) {
			this._cell = cell;
		}

		@Override
		public Value valueOf(Expr.Reference reference) {
			_read.add(reference);
			Cell referCell = findCell(Resolver.getAbsoluteName(_cell, reference.reference()));
			if (referCell == null) {
				return referenceNotFound(reference.reference());
			}
			return valueOf(referCell);
		}

		@Override
		public Argument areaOf(Expr.TableReference table) {
			_read.add(table);
			Range range;
			Collection<Cell> cells;
			try {
				range = _book.getResolver().getRangeFromTable(qualify(Resolver.getAbsoluteName(_cell, table.tableReference())));
				// 範囲のセルを集める前に数える
				countReads((long) range.getRowSize() * range.getColSize());
				// Range.getCells() は行ごとの順(左から右、上から下)。範囲の外の行や列があると IllegalArgumentException
				cells = range.getCells();
			} catch (ReferenceNotFoundException | IllegalArgumentException e) {
				return new Argument.Single(referenceNotFound(table.tableReference()));
			}
			List<Value> values = valuesOf(cells);
			return new ValueArea(range.getRowSize(), range.getColSize(), values);
		}

		@Override
		public Argument bagOf(Expr.GroupReference group) {
			_read.add(group);
			Collection<Cell> cells;
			try {
				cells = _book.getResolver().getCellsFromGroup(qualify(group.groupReference()));
			} catch (ReferenceNotFoundException e) {
				return new Argument.Single(referenceNotFound(group.groupReference()));
			}
			countReads(cells.size());
			return new ValueBag(valuesOf(cells));
		}

		@Override
		public void deletedRead(Expr.Literal deleted) {
			_read.add(deleted);
		}

		/**
		 * 参照先のセルの値を返します。
		 */
		private Value valueOf(Cell referCell) {
			countReads(1);
			checkCalculated(referCell);
			if (isPending(referCell)) {
				throw new NotYetCalculated(List.of(referCell));
			}
			return referCell.getValue();
		}

		/**
		 * 範囲のセルの値を返します。計算していないセルがあれば、まとめて知らせます。
		 */
		private List<Value> valuesOf(Collection<Cell> cells) {
			List<Cell> pending = new ArrayList<>();
			for (Cell cell : cells) {
				checkCalculated(cell);
				if (isPending(cell)) {
					pending.add(cell);
				}
			}
			if (!pending.isEmpty()) {
				throw new NotYetCalculated(pending);
			}
			List<Value> values = new ArrayList<>(cells.size());
			for (Cell cell : cells) {
				values.add(cell.getValue());
			}
			return values;
		}

		/**
		 * 参照先のセルが計算中なら、循環していることを知らせます。
		 */
		private void checkCalculated(Cell referCell) {
			if (referCell.getStatus() == CellStatus.UNDER_CALCULATION) {
				throw new CircularReferenceFound(referCell);
			}
		}

		/**
		 * 参照先のセルが、先に計算する必要があるかどうかを返します。
		 */
		private boolean isPending(Cell referCell) {
			return referCell.getStatus() == CellStatus.REQUIRE_CALCULATION && isCalculable(referCell);
		}

		/**
		 * シート名の付いていない範囲の名前に、計算しているセルのシート名を付けます。
		 */
		private String qualify(String name) {
			return name.contains("!") ? name : _cell.getSheet().getName() + "!" + name;
		}

		/**
		 * 参照しているセルを探します。見つからなければ null を返します。<br>
		 * シート名の付いていない名前は、計算しているセルのシートから探します。
		 * テーブルの中のセルの式では、セルのアドレス(R1C1 など)はそのテーブルのセルを指します。
		 */
		private Cell findCell(String name) {
			Table defaultTable = (_cell instanceof TableCell tableCell) ? tableCell.getTable() : null;
			try {
				if (defaultTable != null && Table.isValidAddressName(name)) {
					return defaultTable.getCell(name);
				}
				return _book.getResolver().getCell(qualify(name));
			} catch (ReferenceNotFoundException | IllegalArgumentException e) {
				// テーブルの行番号・列番号が0のときは IllegalArgumentException になる(TODO #1)
				return null;
			}
		}
	}

}
