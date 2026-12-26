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

import java.util.List;

import com.nissy_ki_chi.picosheet.PicosheetException;

/**
 * テキスト形式の定義か入力値に誤りがあって、読み込めなかったことを表す例外です(DESIGN.md 5.8)。<br>
 * 見つかった誤りを、行と桁を付けてすべて持ちます。
 */
public class TextReadException extends PicosheetException {

	private static final long serialVersionUID = 1L;

	/**
	 * 誤り1つ
	 * @param line 行の番号(1始まり)
	 * @param column 桁の番号(1始まり)
	 * @param message 誤りの説明
	 */
	public record Problem(int line, int column, String message) {

		@Override
		public String toString() {
			return "line " + line + ", column " + column + ": " + message;
		}
	}

	private final transient List<Problem> _problems;

	TextReadException(List<Problem> problems) {
		super(toMessage(problems));
		this._problems = List.copyOf(problems);
	}

	/**
	 * 見つかった誤りを、書かれている順に返します。
	 * @return 誤りの並び(変更できない)
	 */
	public List<Problem> getProblems() {
		return _problems == null ? List.of() : _problems;
	}

	private static String toMessage(List<Problem> problems) {
		StringBuilder sb = new StringBuilder();
		for (Problem problem : problems) {
			if (sb.length() > 0) {
				sb.append('\n');
			}
			sb.append(problem);
		}
		return sb.toString();
	}

}
