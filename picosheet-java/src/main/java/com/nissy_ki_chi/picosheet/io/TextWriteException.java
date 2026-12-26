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
import java.util.stream.Collectors;

import com.nissy_ki_chi.picosheet.PicosheetException;

/**
 * ブックの中に、テキスト形式では書けないものがあったことを表す例外です(DESIGN.md 5.12)。<br>
 * 見つかったものを、名前を付けてすべて持ちます。
 */
public class TextWriteException extends PicosheetException {

	private static final long serialVersionUID = 1L;

	/**
	 * 書けないもの1つ
	 * @param name ブックかシートの名前か、シート名を付けたセル・グループ・テーブルの名前
	 * @param message 書けない理由。英語の短い文で、決まった文言は約束しません
	 */
	public record Problem(String name, String message) {

		@Override
		public String toString() {
			return name + ": " + message;
		}
	}

	private final transient List<Problem> _problems;

	TextWriteException(List<Problem> problems) {
		super(problems.stream().map(Problem::toString).collect(Collectors.joining("\n")));
		this._problems = List.copyOf(problems);
	}

	/**
	 * 書けないものを、書き出す順に返します。
	 * @return 書けないものの並び(変更できない)
	 */
	public List<Problem> getProblems() {
		return _problems == null ? List.of() : _problems;
	}

}
