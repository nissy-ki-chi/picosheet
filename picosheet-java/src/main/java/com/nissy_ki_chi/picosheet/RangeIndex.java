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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 1つのテーブルの範囲への参照の表です(DESIGN.md 3.27)。<br>
 * 範囲を中のセルに展開せず、同じ範囲を1件として持ちます。セルの位置から、そのセルを含む範囲を引けます。<br>
 * 行と列をそれぞれ、長さが2の累乗の区画に分けて登録します。1つのセルを含む区画は、区画の大きさごとに1つしかないので、
 * 範囲がたくさんあっても、そのセルを含まない範囲は調べずに済みます。
 */
final class RangeIndex {

	/**
	 * 範囲の位置です。番号は1から。テーブルの端まで(x)の範囲は、終わりの番号を UNBOUNDED にします。<br>
	 * テーブルの大きさによらないので、行や列が増えても登録し直さずに済みます。
	 */
	record Area(int rowFrom, int colFrom, int rowTo, int colTo) {

		static final int UNBOUNDED = Integer.MAX_VALUE;

		static final Area WHOLE = new Area(1, 1, UNBOUNDED, UNBOUNDED);

		/**
		 * 範囲の書き方(R1C1:R2Cx、RxC3、R3Cx など。相対参照は含まない)を読みます。空の文字列はテーブル全体です。
		 * @return 範囲。番号が0や大きすぎるとき、終わりが始まりより前のときは、セルを含まないので null
		 */
		static Area parse(String range) {
			if (range.isEmpty()) {
				return WHOLE;
			}
			String[] corners = range.split(":");
			String from = corners[0];
			String to = corners[corners.length - 1];
			try {
				Area area = new Area(number(from, 1, from.indexOf('C'), 1),
						number(from, from.indexOf('C') + 1, from.length(), 1),
						number(to, 1, to.indexOf('C'), UNBOUNDED),
						number(to, to.indexOf('C') + 1, to.length(), UNBOUNDED));
				return 1 <= area.rowFrom && area.rowFrom <= area.rowTo && 1 <= area.colFrom && area.colFrom <= area.colTo
						? area : null;
			} catch (NumberFormatException e) {
				return null;
			}
		}

		/**
		 * この大きさのテーブルに収まる範囲かを返します。はみ出す範囲は、計算すると参照のエラーになり、中のセルを読みません。
		 */
		boolean fits(int rowSize, int columnSize) {
			return (rowTo == UNBOUNDED || rowTo <= rowSize) && (colTo == UNBOUNDED || colTo <= columnSize);
		}

		private static int number(String text, int begin, int end, int open) {
			String number = text.substring(begin, end);
			return number.equals("x") ? open : Integer.parseInt(number);
		}
	}

	/**
	 * 範囲と、それを参照しているセルの組です。
	 */
	private record Entry(Area area, Referrers referrers) {
	}

	/**
	 * 範囲から、それを参照しているセルを引く表
	 */
	private final Map<Area, Entry> _areas = new HashMap<>();

	/**
	 * 区画の大きさ(行と列の2の累乗の指数)ごとの、区画の番号から、その区画を含む範囲を引く表
	 */
	private final Map<Integer, Map<Long, Set<Entry>>> _blocks = new TreeMap<>();

	/**
	 * 範囲を参照しているセルを登録します。
	 */
	void add(Area area, Cell referrer) {
		Entry entry = _areas.get(area);
		if (entry == null) {
			entry = new Entry(area, new Referrers());
			_areas.put(area, entry);
			for (long[] row : split(area.rowFrom, area.rowTo)) {
				for (long[] column : split(area.colFrom, area.colTo)) {
					_blocks.computeIfAbsent(size(row[0], column[0]), key -> new HashMap<>())
							.computeIfAbsent(block(row[1], column[1]), key -> new LinkedHashSet<>(2)).add(entry);
				}
			}
		}
		entry.referrers().cells().add(referrer);
	}

	/**
	 * 登録を取り消します。
	 */
	void remove(Area area, Cell referrer) {
		Entry entry = _areas.get(area);
		if (entry == null) {
			return;
		}
		Set<Cell> cells = entry.referrers().cells();
		cells.remove(referrer);
		if (!cells.isEmpty()) {
			return;
		}
		_areas.remove(area);
		for (long[] row : split(area.rowFrom, area.rowTo)) {
			for (long[] column : split(area.colFrom, area.colTo)) {
				Map<Long, Set<Entry>> blocks = _blocks.get(size(row[0], column[0]));
				Set<Entry> set = blocks.get(block(row[1], column[1]));
				set.remove(entry);
				if (set.isEmpty()) {
					blocks.remove(block(row[1], column[1]));
					if (blocks.isEmpty()) {
						_blocks.remove(size(row[0], column[0]));
					}
				}
			}
		}
	}

	boolean isEmpty() {
		return _areas.isEmpty();
	}

	/**
	 * 指定した位置のセルを含む範囲を、1回ずつ返します。テーブルからはみ出す範囲は含みません。
	 * @param row 行(1から)。削除されたセルなど、1より小さければ、どの範囲にも含まれない
	 * @param column 列(1から)
	 * @param rowSize テーブルの行数
	 * @param columnSize テーブルの列数
	 */
	List<Referrers> containing(int row, int column, int rowSize, int columnSize) {
		if (row < 1 || column < 1) {
			return Collections.emptyList();
		}
		List<Referrers> result = new ArrayList<>();
		for (Map.Entry<Integer, Map<Long, Set<Entry>>> blocks : _blocks.entrySet()) {
			int rowLevel = blocks.getKey() / 32;
			int columnLevel = blocks.getKey() % 32;
			for (Entry found : blocks.getValue().getOrDefault(block(row >> rowLevel, column >> columnLevel), Set.of())) {
				if (found.area().fits(rowSize, columnSize)) {
					result.add(found.referrers());
				}
			}
		}
		return result;
	}

	private static int size(long rowLevel, long columnLevel) {
		return (int) (rowLevel * 32 + columnLevel);
	}

	private static long block(long row, long column) {
		return row << 32 | column;
	}

	/**
	 * 番号の範囲を、重ならない区画に分けます。区画は [指数, 番号] で、番号 × 2の指数乗 から 2の指数乗 個を表します。
	 */
	private static List<long[]> split(int from, int to) {
		// 0番はないので、1から始まる範囲は0からにして、区画の数を減らす
		long start = from == 1 ? 0 : from;
		long end = to + 1L;
		List<long[]> blocks = new ArrayList<>();
		while (start < end) {
			int level = Math.min(start == 0 ? 31 : Long.numberOfTrailingZeros(start), 63 - Long.numberOfLeadingZeros(end - start));
			blocks.add(new long[] { level, start >> level });
			start += 1L << level;
		}
		return blocks;
	}

}
