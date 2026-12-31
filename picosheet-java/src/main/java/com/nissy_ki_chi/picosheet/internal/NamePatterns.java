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
package com.nissy_ki_chi.picosheet.internal;

/**
 * 名前(シート・セル・グループ・テーブル)の正規表現です(DESIGN.md 3.15)。<br>
 * 式を字句に分ける <code>FormulaParser</code> と、名前を確かめる <code>Sheet</code>・<code>Cell</code>・<code>Group</code>・<code>Table</code> が同じものを使うように、ここに置きます。
 */
public final class NamePatterns {

	/** シートの名前 */
	public static final String SHEET_NAME = "[a-zA-Z_][a-zA-Z0-9_]*";

	/** セルの名前 */
	public static final String CELL_NAME = "[a-zA-Z_][a-zA-Z0-9_]*";

	/** グループの名前(末尾が @) */
	public static final String GROUP_NAME = "[a-zA-Z_][a-zA-Z0-9_]*@";

	/** テーブルの名前(末尾が #) */
	public static final String TABLE_NAME = "[a-zA-Z_][a-zA-Z0-9_]*#";

	/** テーブルの中のセルの位置(R1C2 など) */
	public static final String ADDRESS = "(R[1-9]?[0-9]*C[1-9]?[0-9]+)";

	/** テーブルの中の範囲(R1C1:R2C2 など。前後の ^ と $ は付けない) */
	public static final String RANGE_BASE =
		"R[0-9]+C[0-9]+:R[0-9]+C[0-9]+|R[0-9]+C[0-9]+:R[0-9]+Cx|R[0-9]+C[0-9]+:RxC[0-9]+|R[0-9]+C[0-9]+:RxCx" + "|" +
		"R[0-9]+Cx|RxC[0-9]+";

	/** テーブルの名前と位置(t#R1C2 など) */
	public static final String TABLE_NAME_WITH_ADDRESS = TABLE_NAME + ADDRESS;

	/** テーブルの名前と範囲(t#R1C1:R2C2 など) */
	public static final String TABLE_NAME_WITH_RANGE = TABLE_NAME + "(?:" + RANGE_BASE + ")";

	/** 式の中に書く位置の、行の部分。番号のほかに、同じ行(R)と、行の差(R[-1])も書ける(DESIGN.md 3.25) */
	private static final String FORMULA_ROW = "R(?:[0-9]+|\\[[+-]?[0-9]+\\])?";

	/** 式の中に書く位置(R1C2、RC2、R[-1]C2 など) */
	public static final String FORMULA_ADDRESS = FORMULA_ROW + "C[0-9]+";

	/** 式の中に書く、両端を指定した範囲(R1C2:RC2 など) */
	public static final String FORMULA_CORNERS = FORMULA_ADDRESS + ":(?:" + FORMULA_ROW + "|Rx)C(?:[0-9]+|x)";

	/** 式の中に書く、差の付いた位置(R[-1]C2)。セルの名前としては読めないので、テーブルの名前がなくても見分けられる */
	public static final String FORMULA_OFFSET_ADDRESS = "R\\[[+-]?[0-9]+\\]C[0-9]+";

	/** 式の中に書く、テーブルの名前と位置 */
	public static final String FORMULA_TABLE_ADDRESS = TABLE_NAME + FORMULA_ADDRESS;

	/** 式の中に書く、テーブルの名前と範囲 */
	public static final String FORMULA_TABLE_RANGE = TABLE_NAME + "(?:" + FORMULA_CORNERS + "|" + FORMULA_ROW + "Cx|RxC[0-9]+)";

	private NamePatterns() {
	}

}
