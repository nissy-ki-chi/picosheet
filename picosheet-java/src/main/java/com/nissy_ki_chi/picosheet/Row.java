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

import java.util.Arrays;

/**
 * Tableオブジェクトの1つの行を構成するオブジェクトです。
 * @author Yusuke
 *
 */
class Row {

	/**
	 * カラムの数。<br>
	 * 配列のインデックスは0から始まるが、Tableのアドレスは1から始まる点に注意。
	 */
	private int _colSize = 0;
	/**
	 * カラムを保持する配列
	 */
	private Cell[] _cols;
	/**
	 * この行オブジェクトを持っているTableオブジェクトへの参照
	 */
	private final Table _table;
	/**
	 * この行がTableの何行目か(1から)。途中に行が挿入されると、Tableが付け直す
	 */
	private int _rowNumber;
	
	/**
	 * このオブジェクトが属すTableオブジェクトと、このオブジェクトのカラムサイズを指定してオブジェクトを初期化します。
	 * @param belongTo このオブジェクトが属すTableオブジェクト
	 * @param rowNumber この行がTableの何行目か(1から)
	 * @param colSize カラムサイズ
	 */
	Row(Table belongTo, int rowNumber, int colSize) {
		if (belongTo == null) throw new NullPointerException("tableがnullです。");
		if (colSize < 0) throw new IllegalArgumentException("colSizeは1以上でなければなりません。");
		_colSize = colSize;
		_table = belongTo;
		_rowNumber = rowNumber;
		_cols = new Cell[_colSize];
		for (int i = 0; i < _colSize; i++) {
			_cols[i] = new TableCell(this);
		}
	}
	
	/**
	 * このオブジェクトが保持しているカラム配列のコピーを返します。
	 * @return カラム配列のコピー
	 */
	Cell[] getCols() {
		return Arrays.copyOf(_cols, _colSize);
	}
	
	/**
	 * 指定したカラム位置のセルを返します。カラムの位置は1から始まる点に注意してください。
	 * @param colPos カラム位置
	 * @return セルオブジェクト
	 */
	Cell getCellByPosition(int colPos) {
		return _cols[colPos-1];
	}
	
	/**
	 * 指定したインデックス番号のセルを返します。インデックス番号は0から始まります。
	 * @param colIndex カラムのインデックス番号
	 * @return セルオブジェクト
	 */
	Cell getCellByIndex(int colIndex) {
		return _cols[colIndex];
	}
	
	/**
	 * このオブジェクトが属しているTableオブジェクトを返します。
	 * @return このオブジェクトの属すTableオブジェクト
	 */
	Table getTable() {
		return _table;
	}

	/**
	 * この行がTableの何行目かを返します。
	 * @return 行番号(1から)
	 */
	int getRowNumber() {
		return _rowNumber;
	}

	/**
	 * 行番号を付け直します。
	 * @param rowNumber 新しい行番号(1から)
	 */
	void setRowNumber(int rowNumber) {
		_rowNumber = rowNumber;
	}
	
	/**
	 * このオブジェクトのカラム数を返します。
	 * @return カラム数
	 */
	int getColSize() {
		return _colSize;
	}
	
	/**
	 * このオブジェクトの指定したカラム位置に、指定した数のカラムを挿入します。
	 * @param position カラムを挿入する位置
	 * @param size 挿入するカラム数
	 */
	void insertColumn(int position, int size) {
		// カラム位置から配列インデックスへの変換
		int index = position -1;
		Cell[] newColumns = new Cell[_colSize + size];
		_colSize = newColumns.length;
		for (int i = 0; i < index; i++) {
			newColumns[i] = _cols[i]; 
		}
		for (int i = index; i < index + size; i++) {
			newColumns[i] = new TableCell(this); 
		}
		int copyFromPos = index;
		for (int i = index + size; i < newColumns.length; i++) {
			newColumns[i]= _cols[copyFromPos];
			copyFromPos++;
		}
		_cols = newColumns;
	}
	
	/**
	 * このオブジェクトの指定したカラム位置から、指定した数のカラムを削除します。
	 * @param position 削除する最初のカラムの位置
	 * @param size 削除するカラム数
	 */
	void deleteColumn(int position, int size) {
		Cell[] newColumns = Arrays.copyOf(_cols, _colSize - size);
		System.arraycopy(_cols, position - 1 + size, newColumns, position - 1, _colSize - size - (position - 1));
		_cols = newColumns;
		_colSize = newColumns.length;
	}
	
	/**
	 * このオブジェクトの末尾に、指定した数のカラムを追加します。
	 * @param size 追加するカラム数
	 */
	void addColumn(int size) {
		Cell[] newColumns = new Cell[_colSize + size];
		int oldColSize = _colSize;
		_colSize = newColumns.length;
		for (int i = 0; i < oldColSize; i++) {
			newColumns[i] = _cols[i]; 
		}
		for (int i = oldColSize; i < _colSize; i++) {
			newColumns[i] = new TableCell(this); 
		}
		_cols = newColumns;
	}
}
