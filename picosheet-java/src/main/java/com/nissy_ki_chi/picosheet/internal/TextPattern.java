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
 * SUMIF の条件や VLOOKUP の完全一致で使う、文字列の型です。<br>
 * * は0文字以上、? は1文字に合い、~* ~? ~~ は記号そのものに合います。それ以外の ~ はただの文字です。
 * 文字列の全体と比べ、大文字と小文字は区別しません。
 */
final class TextPattern {

	private enum Kind {
		CHARACTER, ANY_ONE, ANY_MANY
	}

	private final char[] _characters;
	private final Kind[] _kinds;
	private final int _length;

	TextPattern(String pattern) {
		_characters = new char[pattern.length()];
		_kinds = new Kind[pattern.length()];
		int length = 0;
		for (int i = 0; i < pattern.length(); i++) {
			char c = pattern.charAt(i);
			Kind kind = switch (c) {
				case '*' -> Kind.ANY_MANY;
				case '?' -> Kind.ANY_ONE;
				default -> Kind.CHARACTER;
			};
			if (c == '~' && i + 1 < pattern.length() && "*?~".indexOf(pattern.charAt(i + 1)) >= 0) {
				i++;
				c = pattern.charAt(i);
			}
			_characters[length] = c;
			_kinds[length] = kind;
			length++;
		}
		_length = length;
	}

	/**
	 * 文字列の全体が合うかを返します。合わなければ最後の * まで戻って1文字ずつ延ばすので、
	 * * が多くても、時間は 型の長さ × 文字列の長さ までです。
	 */
	boolean matches(String text) {
		int p = 0;
		int t = 0;
		int star = -1;
		int starText = 0;
		while (t < text.length()) {
			if (p < _length && _kinds[p] == Kind.ANY_MANY) {
				star = p++;
				starText = t;
			} else if (p < _length && (_kinds[p] == Kind.ANY_ONE || sameCharacter(_characters[p], text.charAt(t)))) {
				p++;
				t++;
			} else if (star >= 0) {
				p = star + 1;
				t = ++starText;
			} else {
				return false;
			}
		}
		while (p < _length && _kinds[p] == Kind.ANY_MANY) {
			p++;
		}
		return p == _length;
	}

	/**
	 * String.compareToIgnoreCase と同じ決まりで比べます。
	 */
	private static boolean sameCharacter(char a, char b) {
		return a == b || Character.toLowerCase(Character.toUpperCase(a)) == Character.toLowerCase(Character.toUpperCase(b));
	}

}
