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
 * 1つのブックが使うメモリと時間の上限です(DESIGN.md 3.28)。<br>
 * 小さな定義や入力で、メモリや時間を使い切らないようにするためのものです。超えると {@link LimitExceededException} になります。
 * 上限は、ブックを作るときに決めます。
 * <pre>
 * BookLimits limits = BookLimits.DEFAULT.withMaxCells(5_000_000);
 * Book book = new Book("b", limits);
 * Book loaded = new TextReader().limits(limits).read(text);
 * </pre>
 * 信頼できない定義を読み込むときは、既定値より小さくしてください。
 * @param maxCells セルの数。テーブルの中のセルは、空のものも数えます
 * @param maxCellReads 1回の再計算で読むセルの延べ数。<code>SUM(t#)</code> は、<code>t#</code> のセルの数だけ読みます
 * @param maxTextLength 1回の再計算で、式の結果になる文字列の長さの合計。100桁を超える数値の桁数も加えます
 */
public record BookLimits(long maxCells, long maxCellReads, long maxTextLength) {

	/**
	 * 既定の上限です。セルの数は100万、読むセルの延べ数は5億、文字列の長さの合計は1億です。
	 */
	public static final BookLimits DEFAULT = new BookLimits(1_000_000, 500_000_000, 100_000_000);

	/**
	 * @throws IllegalArgumentException 1より小さい上限がある場合
	 */
	public BookLimits {
		if (maxCells < 1 || maxCellReads < 1 || maxTextLength < 1) {
			throw new IllegalArgumentException("Limits must be 1 or more: maxCells=" + maxCells + ", maxCellReads="
					+ maxCellReads + ", maxTextLength=" + maxTextLength);
		}
	}

	/**
	 * セルの数の上限だけを変えたものを返します。
	 */
	public BookLimits withMaxCells(long maxCells) {
		return new BookLimits(maxCells, maxCellReads, maxTextLength);
	}

	/**
	 * 1回の再計算で読むセルの延べ数の上限だけを変えたものを返します。
	 */
	public BookLimits withMaxCellReads(long maxCellReads) {
		return new BookLimits(maxCells, maxCellReads, maxTextLength);
	}

	/**
	 * 1回の再計算で作る文字列の長さの合計の上限だけを変えたものを返します。
	 */
	public BookLimits withMaxTextLength(long maxTextLength) {
		return new BookLimits(maxCells, maxCellReads, maxTextLength);
	}

}
