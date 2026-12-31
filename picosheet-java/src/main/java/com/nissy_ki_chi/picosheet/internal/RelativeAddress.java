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
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * テーブルの中の式に書く、行の相対参照です(DESIGN.md 3.25)。<br>
 * <code>RC3</code> は式のあるセルと同じ行、<code>R[-1]C3</code> は1つ上の行の3列目を指します。
 * 式の木には書かれたとおりに持ち、参照を登録するときと計算するときに、行番号に直します。
 */
public final class RelativeAddress {

	/**
	 * 位置の中の行。番号か x か [差]。何もなければ同じ行
	 */
	private static final Pattern ROW = Pattern.compile("R([0-9]+|x|\\[[+-]?[0-9]+\\])?(?=C)");

	/**
	 * テーブルの名前を付けずに書ける位置と範囲
	 */
	private static final Pattern BARE = Pattern.compile(NamePatterns.FORMULA_ADDRESS + "|" + NamePatterns.FORMULA_CORNERS);

	/**
	 * 差として読む桁数の上限。これより長ければ、必ずテーブルの外になる
	 */
	private static final int MAX_DIGITS = 9;

	private RelativeAddress() {
	}

	/**
	 * テーブルの名前を付けずに書いた位置か範囲(R1C1、RC3、R1C3:R[-1]C3 など)かを返します。
	 */
	public static boolean isBareAddress(String name) {
		return name.startsWith("R") && BARE.matcher(name).matches();
	}

	/**
	 * テーブルの中の式でだけ使える書き方かを返します。<br>
	 * 相対参照と、テーブルの名前のない範囲が当てはまります。名前だけの R1C1 や RC3 は、テーブルの外ではセルの名前なので含みません。
	 * @param name 式の中に書かれた参照
	 */
	public static boolean needsTable(String name) {
		int sharp = name.indexOf('#');
		return sharp >= 0 ? isRelative(name.substring(sharp + 1)) : name.indexOf(':') >= 0 || name.indexOf('[') >= 0;
	}

	/**
	 * 式の中に書かれた参照の、行の相対参照を行番号に直します。相対参照がなければ、渡されたものを返します。
	 * @param name 式の中に書かれた参照(t#RC3、R[-1]C3、t#R1C3:RC3 など)
	 * @param row 式のあるセルの行(1から)
	 * @return 行番号に直した参照。テーブルの上に出る行は R0 にする(ないセルなので、参照のエラーになる)
	 */
	public static String toAbsolute(String name, int row) {
		int sharp = name.indexOf('#');
		if (sharp < 0 && !isBareAddress(name)) {
			return name;
		}
		String address = name.substring(sharp + 1);
		return isRelative(address) ? name.substring(0, sharp + 1) + absoluteAddress(address, row) : name;
	}

	/**
	 * 行か列が挿入・削除されたときに、位置か範囲を、同じセルを指し続けるように書き換えます。
	 * @param address 式の中に書かれた位置か範囲。テーブルの名前は含まない
	 * @param oldRow 式のあるセルの、前の行。テーブルの外のセルなら0
	 * @param newRow 式のあるセルの、新しい行。テーブルの外のセルなら0
	 * @param shift 参照先のテーブルの番号の動き。参照先が動かないなら null
	 * @return 書き換えた位置か範囲。指していたセルがすべて削除されるなら null
	 */
	public static String shift(String address, int oldRow, int newRow, TableShift shift) {
		boolean relative = isRelative(address);
		String absolute = relative ? absoluteAddress(address, oldRow) : address;
		String shifted = shift == null ? absolute : shift.apply(absolute);
		if (shifted == null || !relative) {
			return shifted;
		}
		// 行は同じ順に並んでいるので、相対参照で書かれていたところだけを相対参照に戻す
		Matcher written = ROW.matcher(address);
		return ROW.matcher(shifted).replaceAll(moved -> {
			written.find();
			Long offset = offset(written);
			if (!isRelative(written) || offset == null) {
				return Matcher.quoteReplacement(isRelative(written) ? written.group() : moved.group());
			}
			long target = oldRow + offset;
			if (target >= 1) {
				target = Long.parseLong(moved.group(1));
			}
			long newOffset = target - newRow;
			return Matcher.quoteReplacement(newOffset == offset ? written.group() : newOffset == 0 ? "R" : "R[" + newOffset + "]");
		});
	}

	/**
	 * 番号だけで書かれていて、最後の行が指定した行かを返します。<br>
	 * その行の式にあれば、RC3 と書くところを R1C3 と書いた誤りとみなせます(DESIGN.md 5.14)。
	 * @param address 位置か範囲。テーブルの名前は含まない
	 */
	public static boolean isFixedAt(String address, int row) {
		List<String> rows = ROW.matcher(address).results().map(result -> result.group(1)).toList();
		// 桁の多すぎる番号と x は、テーブルの中の決まった行ではない
		return !rows.isEmpty() && rows.stream().allMatch(text -> text != null && text.matches("[0-9]{1," + MAX_DIGITS + "}"))
				&& rows.stream().mapToInt(Integer::parseInt).max().getAsInt() == row;
	}

	private static String absoluteAddress(String address, int row) {
		return ROW.matcher(address).replaceAll(result -> {
			if (!isRelative(result)) {
				return Matcher.quoteReplacement(result.group());
			}
			Long offset = offset(result);
			return "R" + (offset == null ? 0 : Math.max(0, row + offset));
		});
	}

	private static boolean isRelative(String address) {
		return ROW.matcher(address).results().anyMatch(RelativeAddress::isRelative);
	}

	private static boolean isRelative(MatchResult row) {
		return row.group(1) == null || row.group(1).startsWith("[");
	}

	/**
	 * 式のあるセルの行との差を返します。桁が多すぎれば null を返します。
	 */
	private static Long offset(MatchResult row) {
		String text = row.group(1);
		if (text == null) {
			return 0L;
		}
		if (!text.startsWith("[") || text.length() > MAX_DIGITS + 3) {
			return null;
		}
		return Long.valueOf(text.substring(1, text.length() - 1));
	}

}
