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
/**
 *
 */
package com.nissy_ki_chi.picosheet.internal;

import java.util.List;

import com.nissy_ki_chi.picosheet.Value;

/**
 * 入力ファイルに丸ごと書いた、テーブルの値です(DESIGN.md 5.14)。
 * @param sheetName シートの名前
 * @param tableName テーブルの名前(末尾の # を含む)
 * @param range 書かれたとおりの範囲(R1C1:RxC7)。テーブルの名前だけなら空の文字列
 * @param firstColumn 最初の列(1から)
 * @param toLastColumn 最後の列までと書いてあれば true。列の数がテーブルと合うことを確かめる
 * @param rows 1行目からの値。どの行も同じ長さで、1行はある
 */
public record TableInput(String sheetName, String tableName, String range, int firstColumn, boolean toLastColumn,
		List<List<Value>> rows) {

	/** 書いてある最後の列(1から) */
	public int lastColumn() {
		return firstColumn + rows.get(0).size() - 1;
	}

	/** 誤りを知らせるときに使う、左辺の完全な名前 */
	public String name() {
		return sheetName + "!" + tableName + range;
	}

	/** テーブルの中のセルの完全な名前 */
	public String cellName(int row, int column) {
		return sheetName + "!" + tableName + "R" + row + "C" + column;
	}

}
