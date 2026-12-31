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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * テーブルの途中に行か列を挿入・削除したときの、番号の動きです(DESIGN.md 3.21)。<br>
 * 式の中の位置(R3C1)や範囲(R1C1:R5C1)を、同じセルを指し続けるように書き換えます。決まりは Excel と同じです。
 * @param axis 行か列か
 * @param position 挿入する位置、または削除する最初の位置(1から)
 * @param count 挿入・削除する数
 * @param deletion 削除なら true、挿入なら false
 * @param oldSize 挿入・削除する前の、行か列の数
 */
public record TableShift(Axis axis, int position, int count, boolean deletion, int oldSize) {

	/** 行か列か */
	public enum Axis {
		ROW, COLUMN
	}

	/**
	 * 位置か範囲。x は「すべて」か「最後まで」を表す。桁の多すぎる番号は、テーブルの外なので書き換えない
	 */
	private static final Pattern ADDRESS =
			Pattern.compile("R([0-9]{1,9}|x)C([0-9]{1,9}|x)(?::R([0-9]{1,9}|x)C([0-9]{1,9}|x))?");

	/**
	 * 位置か範囲を、挿入・削除したあとのものに書き換えます。
	 * @param address 位置か範囲(R3C1、R1C1:R5Cx、RxC1 など)。空の文字列はテーブル全体
	 * @return 書き換えた位置か範囲。変わらなければ渡されたもの。指していたセルがすべて削除されるなら null
	 */
	public String apply(String address) {
		Matcher matcher = ADDRESS.matcher(address);
		if (!matcher.matches()) {
			return address;
		}
		int fromGroup = axis == Axis.ROW ? 1 : 2;
		int toGroup = axis == Axis.ROW ? 3 : 4;
		String from = matcher.group(fromGroup);
		String to = matcher.group(toGroup);
		if (from.equals("x")) {
			// すべての行か列
			return address;
		}
		int start = Integer.parseInt(from);
		if (to == null) {
			return isDeleted(start, start) ? null : replace(address, matcher.start(fromGroup), matcher.end(fromGroup), start, shiftStart(start));
		}
		boolean open = to.equals("x");
		int end = open ? Math.max(start, oldSize) : Integer.parseInt(to);
		if (isDeleted(Math.min(start, end), Math.max(start, end))) {
			return null;
		}
		// 後ろから書き換えると、前の位置がずれない
		String result = address;
		if (!open) {
			result = replace(result, matcher.start(toGroup), matcher.end(toGroup), end, start <= end ? shiftEnd(end) : shiftStart(end));
		}
		return replace(result, matcher.start(fromGroup), matcher.end(fromGroup), start, start <= end ? shiftStart(start) : shiftEnd(start));
	}

	/**
	 * 削除されない行にあるセルの、新しい行番号を返します。
	 * @param row 前の行番号(1から)
	 */
	public int movedRow(int row) {
		return axis == Axis.ROW ? shiftStart(row) : row;
	}

	private boolean isDeleted(int start, int end) {
		return deletion && position <= start && end < position + count;
	}

	/**
	 * 範囲の始まりの番号を動かします。削除された位置にあれば、残る最初の位置にします。
	 */
	private int shiftStart(int index) {
		if (index < position) {
			return index;
		}
		return deletion ? Math.max(position, index - count) : index + count;
	}

	/**
	 * 範囲の終わりの番号を動かします。削除された位置にあれば、残る最後の位置にします。
	 */
	private int shiftEnd(int index) {
		if (index < position) {
			return index;
		}
		return deletion ? Math.max(position - 1, index - count) : index + count;
	}

	private static String replace(String text, int start, int end, int oldIndex, int newIndex) {
		return oldIndex == newIndex ? text : text.substring(0, start) + newIndex + text.substring(end);
	}

}
