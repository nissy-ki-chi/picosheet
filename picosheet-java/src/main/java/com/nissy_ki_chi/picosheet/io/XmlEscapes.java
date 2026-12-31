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
package com.nissy_ki_chi.picosheet.io;

/**
 * XML 1.0 で表せない文字を、<code>&#92;uXXXX</code> と書くための変換です(DESIGN.md 5.13)。<br>
 * 変換した文字列では、<code>\</code> は <code>\\</code> になります。
 * 変換した要素には <code>escaped="true"</code> を付けます。
 */
final class XmlEscapes {

	private XmlEscapes() {
	}

	/**
	 * XML で表せない文字(制御文字、組になっていないサロゲート、U+FFFE、U+FFFF)があるかを返します。
	 */
	static boolean isNeeded(String text) {
		return text.codePoints().anyMatch(XmlEscapes::isInvalid);
	}

	private static boolean isInvalid(int c) {
		return (c < 0x20 && c != '\t' && c != '\n' && c != '\r')
				|| (Character.MIN_SURROGATE <= c && c <= Character.MAX_SURROGATE)
				|| c == 0xFFFE || c == 0xFFFF;
	}

	static String escape(String text) {
		StringBuilder sb = new StringBuilder(text.length());
		text.codePoints().forEach(c -> {
			if (c == '\\') {
				sb.append("\\\\");
			} else if (isInvalid(c)) {
				sb.append(String.format("\\u%04X", c));
			} else {
				sb.appendCodePoint(c);
			}
		});
		return sb.toString();
	}

	/**
	 * <code>escape</code> で変換した文字列を元に戻します。
	 * @throws IllegalArgumentException <code>\</code> のあとの書き方が正しくない場合
	 */
	static String unescape(String text) {
		StringBuilder sb = new StringBuilder(text.length());
		int index = 0;
		while (index < text.length()) {
			char c = text.charAt(index++);
			if (c != '\\') {
				sb.append(c);
			} else if (text.startsWith("\\", index)) {
				sb.append('\\');
				index++;
			} else if (text.startsWith("u", index) && index + 5 <= text.length()
					&& text.substring(index + 1, index + 5).chars().allMatch(XmlEscapes::isHexDigit)) {
				sb.append((char) Integer.parseInt(text.substring(index + 1, index + 5), 16));
				index += 5;
			} else {
				throw new IllegalArgumentException("Expected '\\\\' or '\\uXXXX' in escaped text");
			}
		}
		return sb.toString();
	}

	private static boolean isHexDigit(int c) {
		return ('0' <= c && c <= '9') || ('A' <= c && c <= 'F') || ('a' <= c && c <= 'f');
	}

}
