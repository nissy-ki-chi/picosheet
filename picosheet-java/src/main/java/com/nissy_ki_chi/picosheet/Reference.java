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

import java.util.List;
import java.util.Objects;

/**
 * 式に書かれた参照1つと、それが指すセルです(DESIGN.md 3.26)。<code>Cell.getReferences()</code>で得ます。<br>
 * 呼んだ時点の参照の写しです。あとで式やテーブルの形を変えても変わりません。
 * ただし、<code>cells</code>のセルの値は、いつもそのセルの今の値です。
 *
 * @param kind 参照の種類
 * @param text 式に書かれたままの参照(<code>price</code>、<code>R[-1]C3</code>、<code>#REF!</code>など)
 * @param position 式の中の位置(0始まり。先頭の<code>=</code>は数えない)。<code>Value.Error</code>の位置と同じ数え方
 * @param target 参照が指すものの完全な名前(<code>main!price</code>、<code>main!t#R1C3</code>、<code>main!items@</code>など)。
 *     参照先がないときは、探した名前。削除されたセルへの参照では<code>null</code>
 * @param found 参照先があるか
 * @param used 今の値を計算したときに、この参照を読んだか。<code>IF</code>で選ばれなかった側などは<code>false</code>。
 *     まだ計算していない式では、いつも<code>false</code>
 * @param cells 参照先のセル。テーブルの範囲は行ごとの順(左から右、上から下)。参照先がなければ空
 * @author yusuke nishikawa
 */
public record Reference(Kind kind, String text, int position, String target, boolean found, boolean used,
		List<Cell> cells) {

	/**
	 * 参照の種類です。
	 */
	public enum Kind {
		/**
		 * セル1つ。テーブルの中のセルも含む
		 */
		CELL,
		/**
		 * グループ
		 */
		GROUP,
		/**
		 * テーブル全体か、テーブルの範囲
		 */
		TABLE,
		/**
		 * 削除されたセルへの参照(<code>#REF!</code>)。元の名前は残っていない
		 */
		DELETED
	}

	public Reference {
		Objects.requireNonNull(kind, "Kind cannot be null");
		Objects.requireNonNull(text, "Text cannot be null");
		cells = List.copyOf(cells);
	}

}
