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

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 同じもの(セル、グループ、テーブルの範囲)を参照しているセルの集まりです(DESIGN.md 3.27)。<br>
 * 再計算の順番を決めるときに、グループと範囲を1つの中継点として扱うので、中身ではなくオブジェクトで区別します。
 */
final class Referrers {

	/**
	 * 計算の順番と循環参照の説明が実行のたびに変わらないように、登録した順を保つ
	 */
	private final Set<Cell> _cells = new LinkedHashSet<>(4);

	Set<Cell> cells() {
		return _cells;
	}

}
