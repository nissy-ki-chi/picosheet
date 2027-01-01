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

/**
 * ブックの上限({@link BookLimits})を超えたことを知らせる例外です(DESIGN.md 3.28)。
 * <ul>
 * <li>{@link Kind#CELLS} のときは、セルを増やす前に知らせるので、ブックは変わりません。</li>
 * <li>{@link Kind#CELL_READS} と {@link Kind#TEXT_LENGTH} のときは、再計算を途中で止めます。入れた値や式は残り、
 * まだ計算していないセルは前の値のままで、<code>getStatus()</code> が <code>REQUIRE_CALCULATION</code> になります。
 * 原因を直したあと、{@link Book#recalcEnable()} を呼ぶと、すべて計算し直します。</li>
 * </ul>
 */
public class LimitExceededException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	/**
	 * 上限の種類です。
	 */
	public enum Kind {
		/** セルの数({@link BookLimits#maxCells()}) */
		CELLS("The book would have more than %d cells"),
		/** 1回の再計算で読むセルの延べ数({@link BookLimits#maxCellReads()}) */
		CELL_READS("The recalculation reads more than %d cells in total"),
		/** 1回の再計算で作る文字列の長さの合計({@link BookLimits#maxTextLength()}) */
		TEXT_LENGTH("The recalculation creates more than %d characters of text in total");

		private final String _message;

		Kind(String message) {
			this._message = message;
		}
	}

	private final Kind _kind;
	private final long _limit;

	LimitExceededException(Kind kind, long limit) {
		super(String.format(kind._message, limit));
		this._kind = kind;
		this._limit = limit;
	}

	/**
	 * 超えた上限の種類を返します。
	 */
	public Kind getKind() {
		return _kind;
	}

	/**
	 * 超えた上限の値を返します。
	 */
	public long getLimit() {
		return _limit;
	}

}
