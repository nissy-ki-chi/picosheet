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

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.nissy_ki_chi.picosheet.internal.FormulaParser;
import com.nissy_ki_chi.picosheet.io.TextReadException.Problem;

/**
 * テキスト形式の1つの文です(DESIGN.md 5.3)。<br>
 * コメントと行の前後の空白を除き、続きの行を改行でつないだ文字列を持ちます。
 * 文字列の中の位置から、元のテキストの行と桁を求められます。
 */
final class TextStatement {

	/**
	 * 行頭にあると、前の文の続きになる文字。二項演算子と , | [
	 */
	private static final String CONTINUATION_CHARACTERS = "+-*/^&<>=,|[";

	/**
	 * つないだ行の1つ
	 * @param offset 文の中の、この行の始まりの位置
	 * @param line 元のテキストの行(1始まり)
	 * @param column 元のテキストの桁(1始まり)
	 */
	private record Segment(int offset, int line, int column) {
	}

	private final StringBuilder _text = new StringBuilder();

	/**
	 * _text の文字列。長いテーブルではセルごとに使うので、1回だけ作る。まだ作っていなければ null
	 */
	private String _string = null;
	private final List<Segment> _segments = new ArrayList<>();

	/**
	 * まだ閉じていない括弧の、文の中の位置
	 */
	private final Deque<Integer> _openBrackets = new ArrayDeque<>();

	/**
	 * 誤りがあり、中身を読まない文かどうか
	 */
	private boolean _broken = false;

	private TextStatement() {
	}

	/**
	 * テキスト全体を文に分けます。空行とコメントは捨てます。<br>
	 * 閉じていない文字列や括弧のある文は、誤りとして記録して、結果には含めません。
	 * @param reader 読み込むテキスト
	 * @param problems 見つかった誤りを足すリスト
	 * @return 文の並び
	 */
	static List<TextStatement> split(BufferedReader reader, List<Problem> problems) throws IOException {
		List<TextStatement> statements = new ArrayList<>();
		TextStatement current = null;
		String line;
		int lineNumber = 0;
		while ((line = reader.readLine()) != null) {
			lineNumber++;
			if (lineNumber == 1 && line.startsWith("\uFEFF")) {
				// 先頭の BOM は、桁に数えない
				line = line.substring(1);
			}
			int start = skipSpaces(line, 0);
			if (start == line.length() || line.charAt(start) == '#') {
				continue;
			}
			if (current == null || (current._openBrackets.isEmpty()
					&& CONTINUATION_CHARACTERS.indexOf(line.charAt(start)) < 0)) {
				current = new TextStatement();
				statements.add(current);
			}
			current.append(line, start, lineNumber, problems);
		}
		for (TextStatement statement : statements) {
			if (!statement._broken && !statement._openBrackets.isEmpty()) {
				int open = statement._openBrackets.peek();
				problems.add(statement.problem(open, "Unclosed '" + statement._text.charAt(open) + "'"));
				statement._broken = true;
			}
		}
		statements.removeIf(statement -> statement._broken);
		return statements;
	}

	/**
	 * 1行を足します。コメントと後ろの空白は除きます。
	 */
	private void append(String line, int start, int lineNumber, List<Problem> problems) {
		if (_text.length() > 0) {
			_text.append('\n');
		}
		_string = null;
		int offset = _text.length();
		_segments.add(new Segment(offset, lineNumber, start + 1));

		int end = line.length();
		int quote = -1;
		for (int i = start; i < end; i++) {
			char c = line.charAt(i);
			if (c == '"') {
				// "" は、閉じてすぐ開くのと同じことになるので、区別しなくてよい
				quote = quote < 0 ? i : -1;
			} else if (quote < 0) {
				if (c == '#' && isSpace(line.charAt(i - 1)) && !line.startsWith(FormulaParser.BROKEN_REFERENCE, i)) {
					// コメント。行頭の # は、ここに来る前に読み飛ばしている
					end = i;
				} else if (c == '(' || c == '[') {
					_openBrackets.push(offset + i - start);
				} else if ((c == ')' || c == ']') && !_openBrackets.isEmpty()) {
					_openBrackets.pop();
				}
			}
		}
		while (isSpace(line.charAt(end - 1))) {
			end--;
		}
		_text.append(line, start, end);
		if (quote >= 0) {
			// 文字列は1行の中で閉じる。どこまでが文字列か分からないので、括弧の対応もここで数え直す
			problems.add(problem(offset + quote - start, "Unclosed string"));
			_openBrackets.clear();
			_broken = true;
		}
	}

	/**
	 * 文の文字列を返します。続きの行は、改行でつながっています。
	 */
	String text() {
		if (_string == null) {
			_string = _text.toString();
		}
		return _string;
	}

	/**
	 * 文の中の位置を、元のテキストの行と桁に直して、誤りを作ります。
	 */
	Problem problem(int offset, String message) {
		Segment found = _segments.get(0);
		for (Segment segment : _segments) {
			if (segment.offset() > offset) {
				break;
			}
			found = segment;
		}
		return new Problem(found.line(), found.column() + offset - found.offset(), message);
	}

	/**
	 * 空白でない文字の位置まで進めます。
	 */
	static int skipSpaces(String text, int index) {
		while (index < text.length() && isSpace(text.charAt(index))) {
			index++;
		}
		return index;
	}

	/**
	 * 区切りの空白かどうかを返します。全角の空白は含みません(読めない文字として誤りにする)。
	 */
	static boolean isSpace(char c) {
		return c == ' ' || c == '\t' || c == '\f' || c == '\n';
	}

}
