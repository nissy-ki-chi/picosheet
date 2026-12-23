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

import java.util.List;
import java.util.stream.Collectors;

/**
 * まとめて入れる値(<code>setValues</code>)に誤りがあったことを表す例外です(DESIGN.md 3.19)。<br>
 * 見つかった誤りをすべて持ちます。この例外が投げられたとき、ブックは何も変わっていません。
 */
public class InvalidValuesException extends IllegalArgumentException {

	private static final long serialVersionUID = 1L;

	/**
	 * 誤り1つ
	 * @param name 渡されたとおりのセルの名前
	 * @param message 誤りの説明。英語の短い文で、決まった文言は約束しません
	 */
	public record Problem(String name, String message) {

		@Override
		public String toString() {
			return name + ": " + message;
		}
	}

	private final transient List<Problem> _problems;

	InvalidValuesException(List<Problem> problems) {
		super(problems.stream().map(Problem::toString).collect(Collectors.joining("\n")));
		this._problems = List.copyOf(problems);
	}

	/**
	 * 見つかった誤りを、渡された Map の順に返します。
	 * @return 誤りの並び(変更できない)
	 */
	public List<Problem> getProblems() {
		return _problems == null ? List.of() : _problems;
	}

}
